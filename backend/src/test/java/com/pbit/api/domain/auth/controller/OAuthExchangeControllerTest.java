package com.pbit.api.domain.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.pbit.api.domain.auth.service.LoginResult;
import com.pbit.api.domain.auth.service.OAuthExchangeService;
import com.pbit.api.domain.auth.service.OAuthSignupService;
import com.pbit.api.global.config.CorsConfig;
import com.pbit.api.global.config.SecurityConfig;
import com.pbit.api.global.error.BusinessException;
import com.pbit.api.global.error.ErrorCode;
import com.pbit.api.global.error.ErrorResponseWriter;
import com.pbit.api.support.TestCookieConfig;
import com.pbit.api.support.TestJwtConfig;

import jakarta.servlet.http.Cookie;

// POST /auth/oauth/exchange 웹 계층: 요청 검증, 쿠키 전달·발급·삭제, 인증 없이 호출 가능. 서비스는 목이다.
@WebMvcTest(controllers = OAuthController.class)
@Import({SecurityConfig.class, CorsConfig.class, ErrorResponseWriter.class, TestJwtConfig.class, TestCookieConfig.class})
class OAuthExchangeControllerTest {

	private static final String URL = "/api/v1/auth/oauth/exchange";
	private static final UUID USER_ID = UUID.fromString("5b1c0000-0000-0000-0000-000000000001");
	private static final LoginResult RESULT = new LoginResult(USER_ID, "access.jwt", 1800, true, "raw-refresh");
	private static final String BODY = """
			{ "code": "my-code" }
			""";
	private static final Cookie BROWSER_COOKIE = new Cookie("oauth_browser", "browser-key");

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private OAuthExchangeService oAuthExchangeService;

	// OAuthController 생성에 필요. 이 테스트에서는 쓰지 않는다
	@MockitoBean
	private OAuthSignupService oAuthSignupService;

	@Test
	void 교환에_성공하면_200과_토큰_본문_refresh_쿠키를_주고_브라우저_쿠키를_지운다() throws Exception {
		given(oAuthExchangeService.exchange("my-code", "browser-key")).willReturn(RESULT);

		List<String> cookies = mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(BODY).cookie(BROWSER_COOKIE))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.userId").value(USER_ID.toString()))
			.andExpect(jsonPath("$.accessToken").value("access.jwt"))
			.andExpect(jsonPath("$.expiresIn").value(1800))
			.andExpect(jsonPath("$.onboardingCompleted").value(true))
			// refresh 토큰 원문은 본문에 없고 쿠키로만 나간다
			.andExpect(jsonPath("$.refreshToken").doesNotExist())
			.andReturn().getResponse().getHeaders(HttpHeaders.SET_COOKIE);

		assertThat(cookies).hasSize(2);
		assertThat(cookies).anySatisfy(cookie -> assertThat(cookie)
			.contains("refresh_token=raw-refresh", "Path=/api/v1/auth", "HttpOnly", "SameSite=Lax", "Max-Age=1209600"));
		assertThat(cookies).anySatisfy(cookie -> assertThat(cookie)
			.contains("oauth_browser=", "Path=/api/v1/auth/oauth", "Max-Age=0"));
	}

	@Test
	void 브라우저_쿠키가_없으면_null로_서비스에_넘기고_401() throws Exception {
		given(oAuthExchangeService.exchange("my-code", null)).willThrow(new BusinessException(ErrorCode.OAUTH_CODE_INVALID));

		mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(BODY))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("OAUTH_CODE_INVALID"))
			.andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
	}

	@Test
	void code가_비어_있으면_400이고_서비스를_호출하지_않는다() throws Exception {
		mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{ \"code\": \" \" }").cookie(BROWSER_COOKIE))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
			.andExpect(jsonPath("$.error.fieldErrors[*].field", hasItem("code")));
		verify(oAuthExchangeService, never()).exchange(any(), any());
	}

	@Test
	void 만료된_토큰이_함께_와도_교환할_수_있다() throws Exception {
		given(oAuthExchangeService.exchange("my-code", "browser-key")).willReturn(RESULT);
		String expired = TestJwtConfig.providerAt(TestJwtConfig.NOW.minus(Duration.ofHours(1))).issueAccessToken(USER_ID, "USER");

		mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(BODY).cookie(BROWSER_COOKIE)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + expired))
			.andExpect(status().isOk());
	}

}
