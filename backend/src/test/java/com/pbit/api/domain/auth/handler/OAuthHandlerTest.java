package com.pbit.api.domain.auth.handler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.web.util.UriComponentsBuilder;

import com.pbit.api.domain.auth.service.GoogleLoginResult;
import com.pbit.api.domain.auth.service.GoogleLoginResult.Type;
import com.pbit.api.domain.auth.service.GoogleLoginService;
import com.pbit.api.domain.auth.service.GoogleProfile;
import com.pbit.api.domain.auth.service.OAuthCodeStore;
import com.pbit.api.domain.auth.service.SignupTokenStore;
import com.pbit.api.global.auth.OAuthBrowserCookieFactory;
import com.pbit.api.global.auth.RefreshCookieProperties;
import com.pbit.api.support.TestJwtConfig;

// Google 인증 결과 → 302 주소·브라우저 쿠키. 회원 분기는 목이다.
class OAuthHandlerTest {

	private static final UUID USER_ID = UUID.fromString("5b1c0000-0000-0000-0000-000000000001");
	private static final String WEB = "https://pbit.example";

	private final Clock clock = Clock.fixed(TestJwtConfig.NOW, ZoneOffset.UTC);
	private final GoogleLoginService googleLoginService = mock(GoogleLoginService.class);
	private final OAuthCodeStore codeStore = new OAuthCodeStore(clock);
	private final SignupTokenStore signupTokenStore = new SignupTokenStore(clock);
	// 두 번째 출처는 쓰지 않는다
	private final OAuthRedirector redirector = new OAuthRedirector(List.of(WEB, "https://other.example"));
	private final OAuthSuccessHandler successHandler = new OAuthSuccessHandler(googleLoginService, codeStore, signupTokenStore,
		new OAuthBrowserCookieFactory(new RefreshCookieProperties(true)), redirector);
	private final OAuthFailureHandler failureHandler = new OAuthFailureHandler(redirector);

	private final MockHttpServletRequest request = new MockHttpServletRequest();
	private final MockHttpServletResponse response = new MockHttpServletResponse();

	@Test
	void 기존_회원이면_callback으로_보내고_code는_쿠키를_받은_브라우저에서_쓸_수_있다() throws Exception {
		succeed(new GoogleLoginResult(Type.EXISTING, USER_ID));

		assertThat(response.getStatus()).isEqualTo(302);
		assertThat(response.getRedirectedUrl()).startsWith(WEB + "/auth/callback?code=");
		assertThat(codeStore.take(queryParam("code"), browserKey())).isEqualTo(USER_ID);
	}

	@Test
	void 신규면_닉네임_화면으로_보내고_signupToken에_Google_정보를_연결한다() throws Exception {
		succeed(new GoogleLoginResult(Type.NEW, null));

		assertThat(response.getRedirectedUrl()).startsWith(WEB + "/join/nickname?signupToken=");
		assertThat(signupTokenStore.get(queryParam("signupToken"), browserKey()))
			.isEqualTo(new GoogleProfile("google-sub-1", "dohyun@example.com", true));
		// 주소에 개인정보가 실리지 않는다
		assertThat(response.getRedirectedUrl()).doesNotContain("dohyun", "google-sub-1");
	}

	@Test
	void 브라우저_쿠키는_HttpOnly이고_교환_가입_요청에만_실린다() throws Exception {
		succeed(new GoogleLoginResult(Type.EXISTING, USER_ID));

		assertThat(response.getHeader(HttpHeaders.SET_COOKIE)).contains("oauth_browser=", "Path=/api/v1/auth/oauth",
			"Max-Age=600", "HttpOnly", "Secure", "SameSite=Lax");
	}

	@Test
	void 같은_이메일의_LOCAL_회원이_있으면_email_exists() throws Exception {
		succeed(new GoogleLoginResult(Type.EMAIL_EXISTS, null));

		assertThat(response.getRedirectedUrl()).isEqualTo(WEB + "/login?error=email_exists");
		assertThat(response.getHeader(HttpHeaders.SET_COOKIE)).isNull();
	}

	@Test
	void 거절이면_oauth_failed() throws Exception {
		succeed(new GoogleLoginResult(Type.REJECTED, null));

		assertThat(response.getRedirectedUrl()).isEqualTo(WEB + "/login?error=oauth_failed");
		assertThat(response.getHeader(HttpHeaders.SET_COOKIE)).isNull();
	}

	@Test
	void email_verified가_없으면_미인증으로_본다() throws Exception {
		given(googleLoginService.resolve(any())).willReturn(new GoogleLoginResult(Type.REJECTED, null));

		successHandler.onAuthenticationSuccess(request, response, authentication(null));

		verify(googleLoginService).resolve(new GoogleProfile("google-sub-1", "dohyun@example.com", false));
	}

	@Test
	void Google_인증에_실패하면_oauth_failed이고_세션을_지운다() throws Exception {
		MockHttpSession session = new MockHttpSession();
		request.setSession(session);

		failureHandler.onAuthenticationFailure(request, response, new OAuth2AuthenticationException("access_denied"));

		assertThat(response.getRedirectedUrl()).isEqualTo(WEB + "/login?error=oauth_failed");
		assertThat(session.isInvalid()).isTrue();
	}

	@Test
	void 성공해도_세션을_지운다() throws Exception {
		MockHttpSession session = new MockHttpSession();
		request.setSession(session);

		succeed(new GoogleLoginResult(Type.EXISTING, USER_ID));

		assertThat(session.isInvalid()).isTrue();
	}

	private void succeed(GoogleLoginResult result) throws Exception {
		given(googleLoginService.resolve(any())).willReturn(result);
		successHandler.onAuthenticationSuccess(request, response, authentication(true));
	}

	private static TestingAuthenticationToken authentication(Boolean emailVerified) {
		Map<String, Object> claims = new HashMap<>(Map.of("sub", "google-sub-1", "email", "dohyun@example.com"));
		if (emailVerified != null) {
			claims.put("email_verified", emailVerified);
		}
		OidcIdToken idToken = new OidcIdToken("id-token", TestJwtConfig.NOW, TestJwtConfig.NOW.plusSeconds(60), claims);
		return new TestingAuthenticationToken(new DefaultOidcUser(List.of(), idToken), null);
	}

	private String queryParam(String name) {
		return UriComponentsBuilder.fromUriString(response.getRedirectedUrl()).build().getQueryParams().getFirst(name);
	}

	private String browserKey() {
		return response.getCookie("oauth_browser").getValue();
	}

}
