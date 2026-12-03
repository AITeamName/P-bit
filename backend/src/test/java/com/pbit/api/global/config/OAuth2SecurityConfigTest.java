package com.pbit.api.global.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.pbit.api.domain.auth.handler.OAuthFailureHandler;
import com.pbit.api.domain.auth.handler.OAuthRedirector;
import com.pbit.api.domain.auth.handler.OAuthSuccessHandler;
import com.pbit.api.domain.user.controller.UserController;
import com.pbit.api.domain.user.service.UserService;
import com.pbit.api.global.error.ErrorResponseWriter;
import com.pbit.api.support.TestJwtConfig;

// Google 로그인 체인이 시작·콜백 주소만 맡고, 나머지 API는 JWT 체인이 그대로 맡는지. Google과 통신하지 않는다.
@WebMvcTest(controllers = UserController.class, properties = "app.cors.allowed-origins=https://pbit.example")
@Import({OAuth2SecurityConfig.class, SecurityConfig.class, CorsConfig.class, ErrorResponseWriter.class, TestJwtConfig.class,
	OAuthFailureHandler.class, OAuthRedirector.class, OAuth2SecurityConfigTest.Config.class})
class OAuth2SecurityConfigTest {

	@TestConfiguration
	static class Config {

		@Bean
		ClientRegistrationRepository clientRegistrationRepository() {
			return new InMemoryClientRegistrationRepository(CommonOAuth2Provider.GOOGLE.getBuilder("google")
				.clientId("test-client-id").clientSecret("test-client-secret").build());
		}

	}

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private OAuthSuccessHandler oAuthSuccessHandler;

	// UserController 생성에 필요. 이 테스트에서는 쓰지 않는다
	@MockitoBean
	private UserService userService;

	@Test
	void 시작_주소는_토큰_없이_Google로_보낸다() throws Exception {
		mockMvc.perform(get("/oauth2/authorization/google").param("client", "web"))
			.andExpect(status().isFound())
			.andExpect(header().string(HttpHeaders.LOCATION, allOf(
				startsWith("https://accounts.google.com/"), containsString("client_id=test-client-id"),
				containsString("state="), containsString("redirect_uri=http://localhost/login/oauth2/code/google"))));
	}

	@Test
	void 동의를_취소하고_돌아오면_oauth_failed로_보낸다() throws Exception {
		mockMvc.perform(get("/login/oauth2/code/google").param("error", "access_denied").param("state", "any"))
			.andExpect(status().isFound())
			.andExpect(header().string(HttpHeaders.LOCATION, "https://pbit.example/login?error=oauth_failed"));
	}

	@Test
	void 시작하지_않은_브라우저의_콜백은_oauth_failed로_보낸다() throws Exception {
		mockMvc.perform(get("/login/oauth2/code/google").param("code", "stolen").param("state", "unknown"))
			.andExpect(status().isFound())
			.andExpect(header().string(HttpHeaders.LOCATION, "https://pbit.example/login?error=oauth_failed"));
	}

	@Test
	void 다른_API는_Google로_보내지_않고_401_JSON을_응답한다() throws Exception {
		var result = mockMvc.perform(get("/api/v1/users/me"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("TOKEN_INVALID"))
			.andReturn();
		assertThat(result.getRequest().getSession(false)).isNull();
	}

}
