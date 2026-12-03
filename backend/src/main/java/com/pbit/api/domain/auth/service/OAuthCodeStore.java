package com.pbit.api.domain.auth.service;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.pbit.api.global.error.BusinessException;
import com.pbit.api.global.error.ErrorCode;

// 기존 Google 회원의 로그인용 1회용 code → 회원 ID (api.md 2.5).
// browserKey는 로그인한 브라우저의 쿠키 값이다. 남이 준 code 링크로는 로그인되지 않게 한다
@Component
public class OAuthCodeStore {

	private static final Duration TTL = Duration.ofSeconds(60);

	private final ExpiringTokenStore<Entry> store;

	public OAuthCodeStore(Clock clock) {
		this.store = new ExpiringTokenStore<>(TTL, clock);
	}

	public String issue(UUID userId, String browserKey) {
		return store.issue(new Entry(userId, browserKey));
	}

	// 없음·만료·이미 사용·다른 브라우저 → OAUTH_CODE_INVALID
	public UUID take(String code, String browserKey) {
		return store.take(code)
			.filter(entry -> entry.browserKey().equals(browserKey))
			.map(Entry::userId)
			.orElseThrow(() -> new BusinessException(ErrorCode.OAUTH_CODE_INVALID));
	}

	private record Entry(UUID userId, String browserKey) {
	}

}
