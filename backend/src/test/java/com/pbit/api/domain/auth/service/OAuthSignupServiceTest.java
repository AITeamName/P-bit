package com.pbit.api.domain.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.willReturn;

import java.text.Normalizer;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import com.pbit.api.domain.auth.dto.request.OAuthSignupRequest;
import com.pbit.api.domain.auth.dto.request.SignupRequest.Agreement;
import com.pbit.api.domain.term.entity.TermCode;
import com.pbit.api.domain.user.entity.User;
import com.pbit.api.domain.user.repository.UserRepository;
import com.pbit.api.global.auth.JwtProperties;
import com.pbit.api.global.auth.JwtTokenProvider;
import com.pbit.api.global.config.PasswordEncoderConfig;
import com.pbit.api.global.error.BusinessException;
import com.pbit.api.global.error.ErrorCode;
import com.pbit.api.support.TestJwtConfig;

// 실제 PostgreSQL(Flyway 스키마 + V2 약관 seed)에 Google 회원을 가입시킨다. 테스트마다 롤백된다.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({OAuthSignupService.class, SignupService.class, SignupTokenStore.class, RefreshTokenService.class,
	PasswordEncoderConfig.class, TestJwtConfig.class, OAuthSignupServiceTest.Config.class})
class OAuthSignupServiceTest {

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
	private static final GoogleProfile PROFILE = new GoogleProfile("google-sub-1", "DoHyun@Example.com", true);

	@Autowired
	private OAuthSignupService oAuthSignupService;

	@Autowired
	private SignupTokenStore signupTokenStore;

	@Autowired
	private JwtTokenProvider jwtTokenProvider;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@MockitoSpyBean
	private UserRepository userRepository;

	@Test
	void 가입하면_Google_회원과_약관_동의가_저장되고_토큰이_발급된다() {
		SignupResult result = signup(issueToken(PROFILE), "도현", true);

		Map<String, Object> user = jdbcTemplate.queryForMap("SELECT * FROM users WHERE id = ?", result.userId());
		assertThat(user.get("email")).isEqualTo("dohyun@example.com");
		assertThat(user.get("nickname")).isEqualTo("도현");
		assertThat(user.get("provider")).isEqualTo("GOOGLE");
		assertThat(user.get("provider_id")).isEqualTo("google-sub-1");
		assertThat(user.get("password_hash")).isNull();

		List<Map<String, Object>> agreements = jdbcTemplate.queryForList("""
				SELECT t.code, a.agreed FROM user_term_agreements a JOIN terms t ON t.id = a.term_id
				WHERE a.user_id = ? ORDER BY t.id""", result.userId());
		assertThat(agreements).extracting(row -> row.get("code") + ":" + row.get("agreed"))
			.containsExactly("SERVICE:true", "PRIVACY:true", "AGE_14:true");

		assertThat(jwtTokenProvider.parse(result.accessToken()).userId()).isEqualTo(result.userId());
		assertThat(result.onboardingCompleted()).isFalse();
		assertThat(jdbcTemplate.queryForObject("SELECT client_type FROM refresh_tokens WHERE user_id = ?",
			String.class, result.userId())).isEqualTo("WEB");
	}

	@Test
	void 가입에_성공한_토큰은_다시_쓸_수_없다() {
		String token = issueToken(PROFILE);
		signup(token, "도현", true);

		assertError(token, "다른이름", true, ErrorCode.SIGNUP_TOKEN_INVALID);
	}

	@Test
	void 닉네임이_중복이면_NICKNAME_DUPLICATED이고_같은_토큰으로_다시_가입할_수_있다() {
		userRepository.saveAndFlush(User.createLocal("other@example.com", "$2a$10$hash", "도현", TestJwtConfig.NOW));
		String token = issueToken(PROFILE);

		assertError(token, "도현", true, ErrorCode.NICKNAME_DUPLICATED);
		assertThat(signup(token, "도현2", true).userId()).isNotNull();
	}

	@Test
	void 자모가_나뉜_닉네임은_합쳐서_저장하고_같은_닉네임이면_NICKNAME_DUPLICATED() {
		String decomposed = Normalizer.normalize("도현", Normalizer.Form.NFD);
		SignupResult result = signup(issueToken(PROFILE), decomposed, true);

		assertThat(jdbcTemplate.queryForObject("SELECT nickname FROM users WHERE id = ?", String.class, result.userId()))
			.isEqualTo("도현");
		assertError(issueToken(new GoogleProfile("google-sub-2", "other@example.com", true)), decomposed, true,
			ErrorCode.NICKNAME_DUPLICATED);
	}

	@Test
	void 필수_약관에_동의하지_않으면_REQUIRED_TERMS_NOT_AGREED() {
		assertError(issueToken(PROFILE), "도현", false, ErrorCode.REQUIRED_TERMS_NOT_AGREED);
	}

	@Test
	void 만_14세_이상에_동의하지_않으면_REQUIRED_TERMS_NOT_AGREED() {
		OAuthSignupRequest request = new OAuthSignupRequest(issueToken(PROFILE), "도현", List.of(
			new Agreement(TermCode.SERVICE, true), new Agreement(TermCode.PRIVACY, true),
			new Agreement(TermCode.AGE_14, false)));

		assertThatThrownBy(() -> oAuthSignupService.signup(request, BROWSER))
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException) e).getErrorCode())
			.isEqualTo(ErrorCode.REQUIRED_TERMS_NOT_AGREED);
	}

	@Test
	void 토큰을_받은_뒤_같은_이메일로_LOCAL_가입이_생기면_EMAIL_DUPLICATED() {
		String token = issueToken(PROFILE);
		userRepository.saveAndFlush(User.createLocal("dohyun@example.com", "$2a$10$hash", "다른이름", TestJwtConfig.NOW));

		assertError(token, "도현", true, ErrorCode.EMAIL_DUPLICATED);
	}

	@Test
	void 토큰을_두_개_받아_가입해도_두_번째는_SIGNUP_TOKEN_INVALID() {
		String first = issueToken(PROFILE);
		String second = issueToken(PROFILE);
		signup(first, "도현", true);

		assertError(second, "도현2", true, ErrorCode.SIGNUP_TOKEN_INVALID);
	}

	@Test
	void 확인과_저장_사이에_같은_Google_회원이_가입하면_SIGNUP_TOKEN_INVALID() {
		userRepository.saveAndFlush(User.createGoogle("old@example.com", "google-sub-1", "먼저가입", TestJwtConfig.NOW));
		// 확인할 때는 아직 없던 상황을 만든다. 저장할 때 DB UNIQUE에서 걸린다
		willReturn(Optional.empty()).given(userRepository).findByProviderAndProviderId(any(), anyString());

		assertError(issueToken(PROFILE), "도현", true, ErrorCode.SIGNUP_TOKEN_INVALID);
	}

	@Test
	void 모르는_토큰이거나_다른_브라우저면_SIGNUP_TOKEN_INVALID() {
		assertError("unknown", "도현", true, ErrorCode.SIGNUP_TOKEN_INVALID);

		String otherBrowserToken = signupTokenStore.issue(PROFILE, "other");
		assertError(otherBrowserToken, "도현", true, ErrorCode.SIGNUP_TOKEN_INVALID);
	}

	private String issueToken(GoogleProfile profile) {
		return signupTokenStore.issue(profile, BROWSER);
	}

	private SignupResult signup(String token, String nickname, boolean privacyAgreed) {
		return oAuthSignupService.signup(new OAuthSignupRequest(token, nickname, List.of(
			new Agreement(TermCode.SERVICE, true), new Agreement(TermCode.PRIVACY, privacyAgreed),
			new Agreement(TermCode.AGE_14, true))), BROWSER);
	}

	private void assertError(String token, String nickname, boolean privacyAgreed, ErrorCode errorCode) {
		assertThatThrownBy(() -> signup(token, nickname, privacyAgreed))
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException) e).getErrorCode())
			.isEqualTo(errorCode);
	}

}
