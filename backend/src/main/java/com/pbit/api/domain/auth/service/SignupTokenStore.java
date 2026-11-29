package com.pbit.api.domain.auth.service;

import java.time.Clock;
import java.time.Duration;

import org.springframework.stereotype.Component;

import com.pbit.api.global.error.BusinessException;
import com.pbit.api.global.error.ErrorCode;

// Google 신규 가입용 signupToken → Google 사용자 정보 (api.md 2.5).
// browserKey는 로그인한 브라우저의 쿠키 값이다
@Component
public class SignupTokenStore {

	public static final Duration TTL = Duration.ofMinutes(10);

	private final ExpiringTokenStore<Entry> store;

	public SignupTokenStore(Clock clock) {
		this.store = new ExpiringTokenStore<>(TTL, clock);
	}

	public String issue(GoogleProfile profile, String browserKey) {
		return store.issue(new Entry(profile, browserKey));
	}

	// 토큰은 남긴다. 닉네임 중복 등으로 실패하면 같은 토큰으로 다시 시도할 수 있어야 한다.
	// 없음·만료·이미 사용·다른 브라우저 → SIGNUP_TOKEN_INVALID
	public GoogleProfile get(String signupToken, String browserKey) {
		return store.find(signupToken)
			.filter(entry -> entry.browserKey().equals(browserKey))
			.map(Entry::profile)
			.orElseThrow(() -> new BusinessException(ErrorCode.SIGNUP_TOKEN_INVALID));
	}

	// 가입에 성공한 뒤 부른다
	public void remove(String signupToken) {
		store.take(signupToken);
	}

	private record Entry(GoogleProfile profile, String browserKey) {
	}

}
