package com.pbit.api.domain.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.UUID;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

import com.pbit.api.global.error.BusinessException;
import com.pbit.api.global.error.ErrorCode;
import com.pbit.api.support.MutableClock;
import com.pbit.api.support.TestJwtConfig;

// 1회용 code(60초)와 signupToken(10분)의 유효 시간·재사용·에러 코드
class OAuthTokenStoreTest {

	private static final UUID USER_ID = UUID.fromString("5b1c0000-0000-0000-0000-000000000001");
	private static final String BROWSER = "browser-key";
	private static final GoogleProfile PROFILE = new GoogleProfile("google-sub-1", "dohyun@example.com", true);

	private final MutableClock clock = new MutableClock(TestJwtConfig.NOW);
	private final OAuthCodeStore codeStore = new OAuthCodeStore(clock);
	private final SignupTokenStore signupTokenStore = new SignupTokenStore(clock);

	@Test
	void code는_한_번만_쓸_수_있다() {
		String code = codeStore.issue(USER_ID, BROWSER);

		assertThat(codeStore.take(code, BROWSER)).isEqualTo(USER_ID);
		assertError(() -> codeStore.take(code, BROWSER), ErrorCode.OAUTH_CODE_INVALID);
	}

	@Test
	void code는_60초가_지나면_OAUTH_CODE_INVALID() {
		String code = codeStore.issue(USER_ID, BROWSER);
		clock.advance(Duration.ofSeconds(60));

		assertError(() -> codeStore.take(code, BROWSER), ErrorCode.OAUTH_CODE_INVALID);
	}

	@Test
	void signupToken은_지우기_전까지_다시_쓸_수_있다() {
		String token = signupTokenStore.issue(PROFILE, BROWSER);

		assertThat(signupTokenStore.get(token, BROWSER)).isEqualTo(PROFILE);
		assertThat(signupTokenStore.get(token, BROWSER)).isEqualTo(PROFILE);

		signupTokenStore.remove(token);
		assertError(() -> signupTokenStore.get(token, BROWSER), ErrorCode.SIGNUP_TOKEN_INVALID);
	}

	@Test
	void signupToken은_10분이_지나면_SIGNUP_TOKEN_INVALID() {
		String token = signupTokenStore.issue(PROFILE, BROWSER);

		clock.advance(Duration.ofMinutes(10).minusSeconds(1));
		assertThat(signupTokenStore.get(token, BROWSER)).isEqualTo(PROFILE);

		clock.advance(Duration.ofSeconds(1));
		assertError(() -> signupTokenStore.get(token, BROWSER), ErrorCode.SIGNUP_TOKEN_INVALID);
	}

	@Test
	void code와_signupToken은_서로_바꿔_쓸_수_없다() {
		assertError(() -> codeStore.take(signupTokenStore.issue(PROFILE, BROWSER), BROWSER), ErrorCode.OAUTH_CODE_INVALID);
		assertError(() -> signupTokenStore.get(codeStore.issue(USER_ID, BROWSER), BROWSER), ErrorCode.SIGNUP_TOKEN_INVALID);
	}

	@Test
	void 다른_브라우저에서는_code를_쓸_수_없다() {
		assertError(() -> codeStore.take(codeStore.issue(USER_ID, BROWSER), "other"), ErrorCode.OAUTH_CODE_INVALID);
		assertError(() -> codeStore.take(codeStore.issue(USER_ID, BROWSER), null), ErrorCode.OAUTH_CODE_INVALID);
	}

	@Test
	void 다른_브라우저에서는_signupToken을_쓸_수_없다() {
		String token = signupTokenStore.issue(PROFILE, BROWSER);

		assertError(() -> signupTokenStore.get(token, "other"), ErrorCode.SIGNUP_TOKEN_INVALID);
		assertError(() -> signupTokenStore.get(token, null), ErrorCode.SIGNUP_TOKEN_INVALID);
	}

	private static void assertError(ThrowingCallable callable, ErrorCode errorCode) {
		assertThatThrownBy(callable)
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException) e).getErrorCode())
			.isEqualTo(errorCode);
	}

}
