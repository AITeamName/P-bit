package com.pbit.api.domain.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import com.pbit.api.domain.user.entity.User;
import com.pbit.api.domain.user.repository.UserRepository;
import com.pbit.api.global.auth.JwtProperties;
import com.pbit.api.global.auth.JwtTokenProvider;
import com.pbit.api.global.error.BusinessException;
import com.pbit.api.global.error.ErrorCode;
import com.pbit.api.support.TestJwtConfig;

import jakarta.persistence.EntityManager;

// 실제 PostgreSQL에 Google 회원을 저장해 두고 code를 토큰으로 바꾼다. 테스트마다 롤백된다.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({OAuthExchangeService.class, OAuthCodeStore.class, RefreshTokenService.class, TestJwtConfig.class,
	OAuthExchangeServiceTest.Config.class})
class OAuthExchangeServiceTest {

	@TestConfiguration
	static class Config {

		@Bean
		Clock clock() {
			return Clock.fixed(TestJwtConfig.NOW, ZoneOffset.UTC);
		}

		@Bean
		JwtProperties jwtProperties() {
			return TestJwtConfig.PROPERTIES;
		}

	}

	private static final String BROWSER = "browser-key";

	@Autowired
	private OAuthExchangeService oAuthExchangeService;

	@Autowired
	private OAuthCodeStore oAuthCodeStore;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private JwtTokenProvider jwtTokenProvider;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private EntityManager entityManager;

	private User user;

	@BeforeEach
	void Google_회원을_저장한다() {
		user = userRepository.saveAndFlush(
			User.createGoogle("dohyun@example.com", "google-sub-1", "도현", TestJwtConfig.NOW));
	}

	@Test
	void code를_교환하면_Access와_웹용_Refresh를_발급한다() {
		LoginResult result = oAuthExchangeService.exchange(oAuthCodeStore.issue(user.getId(), BROWSER), BROWSER);

		assertThat(result.userId()).isEqualTo(user.getId());
		assertThat(jwtTokenProvider.parse(result.accessToken()).userId()).isEqualTo(user.getId());
		assertThat(result.expiresIn()).isEqualTo(1800);
		assertThat(result.onboardingCompleted()).isFalse();
		Map<String, Object> saved = jdbcTemplate.queryForMap("SELECT user_id, client_type FROM refresh_tokens WHERE token_hash = ?",
			RefreshTokenHasher.hash(result.refreshToken()));
		assertThat(saved.get("user_id")).isEqualTo(user.getId());
		assertThat(saved.get("client_type")).isEqualTo("WEB");
	}

	@Test
	void 이미_쓴_code면_OAUTH_CODE_INVALID() {
		String code = oAuthCodeStore.issue(user.getId(), BROWSER);
		oAuthExchangeService.exchange(code, BROWSER);

		assertCodeInvalid(code, BROWSER);
	}

	@Test
	void 다른_브라우저면_OAUTH_CODE_INVALID() {
		assertCodeInvalid(oAuthCodeStore.issue(user.getId(), BROWSER), "other");
	}

	@Test
	void 없는_회원이면_OAUTH_CODE_INVALID() {
		assertCodeInvalid(oAuthCodeStore.issue(UUID.randomUUID(), BROWSER), BROWSER);
	}

	@Test
	void code를_받은_뒤_탈퇴했으면_OAUTH_CODE_INVALID() {
		String code = oAuthCodeStore.issue(user.getId(), BROWSER);
		jdbcTemplate.update("UPDATE users SET deleted_at = ? WHERE id = ?", Timestamp.from(TestJwtConfig.NOW), user.getId());
		// SQL로 바꾼 값을 다시 읽도록 JPA가 들고 있는 객체를 비운다
		entityManager.clear();

		assertCodeInvalid(code, BROWSER);
	}

	private void assertCodeInvalid(String code, String browserKey) {
		assertThatThrownBy(() -> oAuthExchangeService.exchange(code, browserKey))
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException) e).getErrorCode())
			.isEqualTo(ErrorCode.OAUTH_CODE_INVALID);
	}

}
