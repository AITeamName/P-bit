package com.pbit.api.domain.auth.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;

import com.pbit.api.support.MutableClock;
import com.pbit.api.support.TestJwtConfig;

class ExpiringTokenStoreTest {

	private final MutableClock clock = new MutableClock(TestJwtConfig.NOW);
	private final ExpiringTokenStore<String> store = new ExpiringTokenStore<>(Duration.ofSeconds(60), clock);

	@Test
	void 발급한_토큰으로_값을_꺼낸다() {
		assertThat(store.take(store.issue("값"))).contains("값");
	}

	@Test
	void 같은_값이어도_토큰은_매번_다르다() {
		assertThat(store.issue("값")).isNotEqualTo(store.issue("값"));
	}

	@Test
	void 꺼낸_토큰은_다시_쓸_수_없다() {
		String token = store.issue("값");
		store.take(token);

		assertThat(store.take(token)).isEmpty();
		assertThat(store.find(token)).isEmpty();
	}

	@Test
	void 확인만_하면_토큰이_남는다() {
		String token = store.issue("값");

		assertThat(store.find(token)).contains("값");
		assertThat(store.find(token)).contains("값");
	}

	@Test
	void 만료_직전까지_쓸_수_있고_만료_시각부터는_쓸_수_없다() {
		String token = store.issue("값");

		clock.advance(Duration.ofSeconds(59));
		assertThat(store.find(token)).contains("값");

		clock.advance(Duration.ofSeconds(1));
		assertThat(store.find(token)).isEmpty();
		assertThat(store.take(token)).isEmpty();
	}

	@Test
	void 없는_토큰이나_null이면_비어_있다() {
		assertThat(store.take("unknown")).isEmpty();
		assertThat(store.take(null)).isEmpty();
		assertThat(store.find("unknown")).isEmpty();
		assertThat(store.find(null)).isEmpty();
	}

	@Test
	void 발급할_때_만료된_토큰을_정리한다() {
		store.issue("버려진 값");
		clock.advance(Duration.ofSeconds(60));
		store.issue("새 값");

		assertThat(store.size()).isEqualTo(1);
	}

	@Test
	void 동시에_꺼내도_한_번만_성공한다() throws Exception {
		String token = store.issue("값");
		int threads = 16;
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(threads);
		try {
			List<Future<Optional<String>>> results = new ArrayList<>();
			for (int i = 0; i < threads; i++) {
				results.add(executor.submit(() -> {
					start.await();
					return store.take(token);
				}));
			}
			start.countDown();

			int success = 0;
			for (Future<Optional<String>> result : results) {
				success += result.get().isPresent() ? 1 : 0;
			}
			assertThat(success).isEqualTo(1);
		} finally {
			executor.shutdownNow();
		}
	}

}
