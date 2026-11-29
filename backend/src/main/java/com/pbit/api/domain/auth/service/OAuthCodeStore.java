package com.pbit.api.domain.auth.service;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.pbit.api.global.error.BusinessException;
import com.pbit.api.global.error.ErrorCode;

// 기존 Google 회원의 로그인용 1회용 code → 회원 ID (api.md 2.5)
@Component
public class OAuthCodeStore {

	private static final Duration TTL = Duration.ofSeconds(60);

	private final ExpiringTokenStore<UUID> store;

	public OAuthCodeStore(Clock clock) {
		this.store = new ExpiringTokenStore<>(TTL, clock);
	}

	public String issue(UUID userId) {
		return store.issue(userId);
	}

	// 없음·만료·이미 사용 → OAUTH_CODE_INVALID
	public UUID take(String code) {
		return store.take(code).orElseThrow(() -> new BusinessException(ErrorCode.OAUTH_CODE_INVALID));
	}

}
