package com.pbit.api.domain.user.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.Map;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.jdbc.core.JdbcTemplate;

import com.pbit.api.domain.event.entity.EventType;
import com.pbit.api.domain.event.entity.Judgement;
import com.pbit.api.domain.event.entity.PromptEvent;
import com.pbit.api.domain.event.repository.PromptEventRepository;
import com.pbit.api.domain.session.entity.CoachingSession;
import com.pbit.api.domain.session.repository.CoachingSessionRepository;
import com.pbit.api.domain.user.entity.Domain;
import com.pbit.api.domain.user.entity.Level;
import com.pbit.api.domain.user.entity.LevelHistory;
import com.pbit.api.domain.user.entity.User;
import com.pbit.api.global.error.BusinessException;
import com.pbit.api.global.error.ErrorCode;
import com.pbit.api.support.TestJwtConfig;

// 실제 PostgreSQL(Flyway 스키마)에 진단 판정으로 레벨 이력을 저장한다. 테스트마다 롤백된다.
// 확정할 수 없는 이벤트는 서버 코드의 잘못이라 INTERNAL_ERROR다
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class LevelHistoryRepositoryTest {

	@Autowired
	private LevelHistoryRepository levelHistoryRepository;

	@Autowired
	private PromptEventRepository promptEventRepository;

	@Autowired
	private CoachingSessionRepository coachingSessionRepository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private CoachingSession session;

	@BeforeEach
	void 회원과_온보딩_세션을_저장한다() {
		User user = userRepository.saveAndFlush(
			User.createLocal("dohyun@example.com", "$2a$10$hash", "도현", TestJwtConfig.NOW));
		session = start(user);
	}

	@Test
	void 진단_판정으로_레벨을_확정하면_판정과_세션_값이_저장된다() {
		PromptEvent event = saveEvent(session, judgement(Level.LV2, true, false));

		LevelHistory saved = levelHistoryRepository.saveAndFlush(LevelHistory.confirm(session, event, TestJwtConfig.NOW));

		Map<String, Object> row = jdbcTemplate.queryForMap("SELECT * FROM level_histories WHERE id = ?", saved.getId());
		assertThat(row.get("user_id")).isEqualTo(session.getUserId());
		assertThat(row.get("session_id")).isEqualTo(session.getId());
		assertThat(row.get("event_id")).isEqualTo(event.getId());
		assertThat(row.get("level")).isEqualTo("LV2");
		assertThat(row.get("fulfillment_rate")).isEqualTo(new BigDecimal("0.500"));
		assertThat(row.get("is_onboarding")).isEqualTo(true);
		assertThat(row.get("domain")).isEqualTo("MARKETING");
		assertThat(row.get("rubric_version")).isEqualTo("v1.0");
	}

	@Test
	void 레벨을_바꿀_수_없는_판정이면_확정하지_않는다() {
		PromptEvent event = saveEvent(session, judgement(Level.LV2, false, false));

		assertInternalError(() -> LevelHistory.confirm(session, event, TestJwtConfig.NOW));
	}

	@Test
	void degraded_판정이면_확정하지_않는다() {
		PromptEvent event = saveEvent(session, judgement(null, true, true));

		assertInternalError(() -> LevelHistory.confirm(session, event, TestJwtConfig.NOW));
	}

	@Test
	void 다른_세션의_판정이면_확정하지_않는다() {
		CoachingSession other = start(userRepository.findById(session.getUserId()).orElseThrow());
		PromptEvent event = saveEvent(other, judgement(Level.LV2, true, false));

		assertInternalError(() -> LevelHistory.confirm(session, event, TestJwtConfig.NOW));
	}

	@Test
	void 첫_입력이_아닌_판정이면_확정하지_않는다() {
		PromptEvent event = saveEvent(session, EventType.ASSEMBLED, judgement(Level.LV3, true, false));

		assertInternalError(() -> LevelHistory.confirm(session, event, TestJwtConfig.NOW));
	}

	private CoachingSession start(User user) {
		return coachingSessionRepository.saveAndFlush(
			CoachingSession.startOnboarding(user.getId(), Domain.MARKETING, "fixed_marketing_001", TestJwtConfig.NOW));
	}

	private PromptEvent saveEvent(CoachingSession target, Judgement judgement) {
		return saveEvent(target, EventType.INITIAL, judgement);
	}

	private PromptEvent saveEvent(CoachingSession target, EventType eventType, Judgement judgement) {
		return promptEventRepository.saveAndFlush(PromptEvent.record(target, eventType, 1,
			"이번 분기 캠페인 성과 보고서를 작성해줘", 0, judgement, null, TestJwtConfig.NOW));
	}

	private static Judgement judgement(Level level, boolean mutable, boolean degraded) {
		return degraded
			? new Judgement(null, null, "[]", null, null, null, null, mutable, null, true, 22, "v1.0", "judge-model")
			: new Judgement("{}", "[]", "[]", (short) 6, (short) 3, new BigDecimal("0.500"), level, mutable, null, false, 22,
				"v1.0", "judge-model");
	}

	private static void assertInternalError(ThrowingCallable callable) {
		assertThatThrownBy(callable)
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException) e).getErrorCode())
			.isEqualTo(ErrorCode.INTERNAL_ERROR);
	}

}
