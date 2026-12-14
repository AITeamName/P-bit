package com.pbit.api.domain.session.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import com.pbit.api.domain.session.entity.Channel;
import com.pbit.api.domain.session.entity.CoachingMode;
import com.pbit.api.domain.session.entity.CoachingSession;
import com.pbit.api.domain.session.entity.SessionStatus;
import com.pbit.api.domain.user.entity.Domain;
import com.pbit.api.domain.user.entity.User;
import com.pbit.api.domain.user.repository.UserRepository;
import com.pbit.api.global.error.BusinessException;
import com.pbit.api.global.error.ErrorCode;
import com.pbit.api.support.TestJwtConfig;

import jakarta.persistence.EntityManager;

// 실제 PostgreSQL(Flyway 스키마)에 저장해 컬럼 매핑과 제약을 확인한다. 테스트마다 롤백된다.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class CoachingSessionRepositoryTest {

	@Autowired
	private CoachingSessionRepository coachingSessionRepository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private EntityManager entityManager;

	private UUID userId;

	@BeforeEach
	void 회원을_저장한다() {
		userId = userRepository.saveAndFlush(
			User.createLocal("dohyun@example.com", "$2a$10$hash", "도현", TestJwtConfig.NOW)).getId();
	}

	@Test
	void 온보딩_세션을_시작하면_진단_웹_진행중으로_저장된다() {
		CoachingSession saved = start();

		Map<String, Object> row = jdbcTemplate.queryForMap("SELECT * FROM coaching_sessions WHERE id = ?", saved.getId());
		assertThat(row.get("user_id")).isEqualTo(userId);
		assertThat(row.get("mode")).isEqualTo("DIAGNOSE");
		assertThat(row.get("is_onboarding")).isEqualTo(true);
		assertThat(row.get("channel")).isEqualTo("WEB");
		assertThat(row.get("domain")).isEqualTo("MARKETING");
		assertThat(row.get("task_id")).isEqualTo("fixed_marketing_001");
		assertThat(row.get("status")).isEqualTo("IN_PROGRESS");
		assertThat(row.get("current_round")).isEqualTo(0);
		assertThat(row.get("language")).isEqualTo("ko");
		assertThat(row.get("rubric_version")).isNull();
		assertThat(row.get("completed_at")).isNull();
	}

	@Test
	void DB에_저장된_값을_읽는다() {
		CoachingSession saved = start();
		jdbcTemplate.update("""
				UPDATE coaching_sessions SET mode = 'REVIEW', channel = 'SIDEBAR', status = 'ABANDONED',
				current_round = 2, focus_element = 'audience' WHERE id = ?
				""", saved.getId());
		// SQL로 바꾼 값을 다시 읽도록 JPA가 들고 있는 객체를 비운다
		entityManager.clear();

		CoachingSession found = coachingSessionRepository.findById(saved.getId()).orElseThrow();
		assertThat(found.getMode()).isEqualTo(CoachingMode.REVIEW);
		assertThat(found.getChannel()).isEqualTo(Channel.SIDEBAR);
		assertThat(found.getStatus()).isEqualTo(SessionStatus.ABANDONED);
		assertThat(found.getDomain()).isEqualTo(Domain.MARKETING);
		assertThat(found.getCurrentRound()).isEqualTo(2);
		assertThat(found.getFocusElement()).isEqualTo("audience");
		assertThat(found.getStartedAt()).isEqualTo(TestJwtConfig.NOW);
	}

	@Test
	void 루브릭_버전은_첫_판정에서만_기록된다() {
		CoachingSession saved = start();

		saved.recordRubricVersion("v1.0");
		saved.recordRubricVersion("v1.1");
		coachingSessionRepository.flush();

		assertThat(jdbcTemplate.queryForObject("SELECT rubric_version FROM coaching_sessions WHERE id = ?",
			String.class, saved.getId())).isEqualTo("v1.0");
	}

	@Test
	void 도메인이_없으면_저장할_수_없다() {
		assertThatThrownBy(() -> coachingSessionRepository.saveAndFlush(
			CoachingSession.startOnboarding(userId, null, "fixed_marketing_001", TestJwtConfig.NOW)))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void DB도_언어가_NULL인_것을_막는다() {
		CoachingSession saved = start();

		assertThatThrownBy(() -> jdbcTemplate.update("UPDATE coaching_sessions SET language = NULL WHERE id = ?", saved.getId()))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void 없는_회원의_세션은_저장할_수_없다() {
		assertThatThrownBy(() -> coachingSessionRepository.saveAndFlush(
			CoachingSession.startOnboarding(UUID.randomUUID(), Domain.MARKETING, "fixed_marketing_001", TestJwtConfig.NOW)))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void 진행_중_온보딩_세션_조회는_온보딩이고_상태가_맞는_것만_돌려준다() {
		CoachingSession inProgress = start();
		CoachingSession completed = start();
		completed.complete(TestJwtConfig.NOW);
		coachingSessionRepository.saveAndFlush(completed);
		entityManager.clear();

		assertThat(coachingSessionRepository.findByUserIdAndOnboardingTrueAndStatus(userId, SessionStatus.IN_PROGRESS))
			.extracting(CoachingSession::getId)
			.containsExactly(inProgress.getId());
		assertThat(coachingSessionRepository.findByUserIdAndOnboardingTrueAndStatus(UUID.randomUUID(), SessionStatus.IN_PROGRESS))
			.isEmpty();
	}

	@Test
	void 이탈_처리하면_ABANDONED로_저장되고_끝난_세션은_이탈_처리할_수_없다() {
		CoachingSession session = start();
		session.abandon();
		coachingSessionRepository.saveAndFlush(session);

		assertThat(jdbcTemplate.queryForObject("SELECT status FROM coaching_sessions WHERE id = ?", String.class, session.getId()))
			.isEqualTo("ABANDONED");
		assertThatThrownBy(session::abandon)
			.isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.SESSION_STATE_INVALID));
	}

	private CoachingSession start() {
		return coachingSessionRepository.saveAndFlush(
			CoachingSession.startOnboarding(userId, Domain.MARKETING, "fixed_marketing_001", TestJwtConfig.NOW));
	}

}
