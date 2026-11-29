package com.pbit.api.domain.auth.service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

// 랜덤 토큰 → 값을 정해진 시간 동안만 서버 메모리에 보관한다.
// 서버가 재시작되면 사라진다. 서버를 2대 이상으로 늘리면 DB나 Redis로 옮겨야 한다
final class ExpiringTokenStore<T> {

	private static final int TOKEN_BYTES = 32; // 256비트 난수
	private static final SecureRandom RANDOM = new SecureRandom();

	private final Map<String, Entry<T>> entries = new ConcurrentHashMap<>();
	private final Duration ttl;
	private final Clock clock;

	ExpiringTokenStore(Duration ttl, Clock clock) {
		this.ttl = ttl;
		this.clock = clock;
	}

	String issue(T value) {
		Instant now = clock.instant();
		// 쓰지 않고 버려진 토큰이 쌓이지 않게 발급할 때 정리한다
		entries.values().removeIf(entry -> entry.isExpired(now));

		String token = generateToken();
		entries.put(token, new Entry<>(value, now.plus(ttl)));
		return token;
	}

	// 값만 확인하고 토큰은 남긴다
	Optional<T> find(String token) {
		return token == null ? Optional.empty() : valueOf(entries.get(token));
	}

	// 값을 꺼내면서 토큰을 없앤다. 동시에 두 번 불러도 한 번만 값이 나온다
	Optional<T> take(String token) {
		return token == null ? Optional.empty() : valueOf(entries.remove(token));
	}

	int size() {
		return entries.size();
	}

	private Optional<T> valueOf(Entry<T> entry) {
		return Optional.ofNullable(entry)
			.filter(found -> !found.isExpired(clock.instant()))
			.map(Entry::value);
	}

	private static String generateToken() {
		byte[] bytes = new byte[TOKEN_BYTES];
		RANDOM.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	private record Entry<T>(T value, Instant expiresAt) {

		boolean isExpired(Instant now) {
			return !now.isBefore(expiresAt);
		}

	}

}
