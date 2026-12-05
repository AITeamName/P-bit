package com.pbit.api.domain.auth.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import com.pbit.api.domain.auth.service.GoogleLoginResult.Type;
import com.pbit.api.domain.user.entity.User;
import com.pbit.api.domain.user.repository.UserRepository;
import com.pbit.api.support.TestJwtConfig;

import jakarta.persistence.EntityManager;

// 실제 PostgreSQL에 회원을 저장해 두고 Google 사용자를 분기한다. 테스트마다 롤백된다.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(GoogleLoginService.class)
class GoogleLoginServiceTest {

	private static final String SUB = "google-sub-1";
	private static final String EMAIL = "dohyun@example.com";

	@Autowired
	private GoogleLoginService googleLoginService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private EntityManager entityManager;

	@Test
	void 같은_고유_ID의_회원이_있으면_기존_회원이다() {
		User user = saveGoogle(SUB);

		assertThat(resolve(SUB, EMAIL, true)).isEqualTo(new GoogleLoginResult(Type.EXISTING, user.getId()));
	}

	@Test
	void Google_이메일이_바뀌어도_고유_ID가_같으면_기존_회원이다() {
		User user = saveGoogle(SUB);

		assertThat(resolve(SUB, "changed@example.com", true)).isEqualTo(new GoogleLoginResult(Type.EXISTING, user.getId()));
	}

	@Test
	void 고유_ID도_이메일도_없으면_신규다() {
		assertThat(resolve(SUB, EMAIL, true)).isEqualTo(new GoogleLoginResult(Type.NEW, null));
	}

	@Test
	void 같은_이메일의_LOCAL_회원이_있으면_대소문자와_관계없이_EMAIL_EXISTS() {
		saveLocal();

		assertType(resolve(SUB, "DoHyun@Example.com", true), Type.EMAIL_EXISTS);
	}

	@Test
	void 같은_이메일을_다른_Google_회원이_쓰고_있으면_거절한다() {
		saveGoogle("google-sub-2");

		assertType(resolve(SUB, EMAIL, true), Type.REJECTED);
	}

	@Test
	void 탈퇴한_Google_회원이면_거절한다() {
		delete(saveGoogle(SUB));

		assertType(resolve(SUB, EMAIL, true), Type.REJECTED);
	}

	@Test
	void 같은_이메일의_LOCAL_회원이_탈퇴했으면_거절한다() {
		delete(saveLocal());

		assertType(resolve(SUB, EMAIL, true), Type.REJECTED);
	}

	@Test
	void 이메일이_미인증이면_신규도_기존_회원도_거절한다() {
		assertType(resolve(SUB, EMAIL, false), Type.REJECTED);

		saveGoogle(SUB);
		assertType(resolve(SUB, EMAIL, false), Type.REJECTED);
	}

	@Test
	void 고유_ID나_이메일이_없으면_거절한다() {
		assertType(resolve(null, EMAIL, true), Type.REJECTED);
		assertType(resolve(SUB, null, true), Type.REJECTED);
		assertType(resolve(SUB, " ", true), Type.REJECTED);
	}

	private GoogleLoginResult resolve(String providerId, String email, boolean emailVerified) {
		return googleLoginService.resolve(new GoogleProfile(providerId, email, emailVerified));
	}

	private void assertType(GoogleLoginResult result, Type type) {
		assertThat(result).isEqualTo(new GoogleLoginResult(type, null));
	}

	private User saveGoogle(String providerId) {
		return userRepository.saveAndFlush(User.createGoogle(EMAIL, providerId, "도현", TestJwtConfig.NOW));
	}

	private User saveLocal() {
		return userRepository.saveAndFlush(User.createLocal(EMAIL, "$2a$10$hash", "도현", TestJwtConfig.NOW));
	}

	private void delete(User user) {
		jdbcTemplate.update("UPDATE users SET deleted_at = ? WHERE id = ?", Timestamp.from(TestJwtConfig.NOW), user.getId());
		// SQL로 바꾼 값을 다시 읽도록 JPA가 들고 있는 객체를 비운다
		entityManager.clear();
	}

}
