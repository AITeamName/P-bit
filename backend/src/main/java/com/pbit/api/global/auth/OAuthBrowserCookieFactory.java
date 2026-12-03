package com.pbit.api.global.auth;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;

import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

// Google 로그인을 시작한 브라우저에만 code·signupToken을 쓰게 하는 쿠키.
// 공격자가 자기 code 링크를 남에게 열게 해도 쿠키가 없어 로그인되지 않는다
// - Path=/api/v1/auth/oauth: 교환·가입 요청에만 실린다
@Component
@RequiredArgsConstructor
public class OAuthBrowserCookieFactory {

	public static final String COOKIE_NAME = "oauth_browser";
	static final String COOKIE_PATH = "/api/v1/auth/oauth";
	private static final String SAME_SITE = "Lax";
	private static final int KEY_BYTES = 32; // 256비트 난수
	private static final SecureRandom RANDOM = new SecureRandom();

	private final RefreshCookieProperties cookieProperties;

	public String generateKey() {
		byte[] bytes = new byte[KEY_BYTES];
		RANDOM.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	public ResponseCookie create(String browserKey, Duration maxAge) {
		return base(browserKey).maxAge(maxAge).build();
	}

	public ResponseCookie delete() {
		return base("").maxAge(Duration.ZERO).build();
	}

	private ResponseCookie.ResponseCookieBuilder base(String value) {
		return ResponseCookie.from(COOKIE_NAME, value)
				.httpOnly(true)
				.secure(cookieProperties.secure())
				.sameSite(SAME_SITE)
				.path(COOKIE_PATH);
	}

}
