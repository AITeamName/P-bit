package com.pbit.api.domain.session.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.UUID;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import com.pbit.api.domain.event.entity.EventType;
import com.pbit.api.domain.event.entity.Judgement;
import com.pbit.api.domain.event.entity.PromptEvent;
import com.pbit.api.domain.event.repository.PromptEventRepository;
import com.pbit.api.domain.event.service.PromptEventService;
import com.pbit.api.domain.record.entity.AfterAuthoredBy;
import com.pbit.api.domain.record.entity.AttributeSelection;
import com.pbit.api.domain.record.entity.BeforeAfterRecord;
import com.pbit.api.domain.record.entity.DrilldownInputType;
import com.pbit.api.domain.record.entity.PreferredSide;
import com.pbit.api.domain.record.repository.BeforeAfterRecordRepository;
import com.pbit.api.domain.record.service.BeforeAfterRecordService;
import com.pbit.api.domain.session.entity.CoachingSession;
import com.pbit.api.domain.session.entity.DiagnosisStep;
import com.pbit.api.domain.session.entity.SessionStatus;
import com.pbit.api.domain.session.repository.CoachingSessionRepository;
import com.pbit.api.domain.user.entity.Domain;
import com.pbit.api.domain.user.entity.Level;
import com.pbit.api.domain.user.entity.User;
import com.pbit.api.domain.user.repository.UserRepository;
import com.pbit.api.global.error.BusinessException;
import com.pbit.api.global.error.ErrorCode;
import com.pbit.api.support.TestJwtConfig;

import jakarta.persistence.EntityManager;

// 실제 PostgreSQL에 판정·기록을 쌓아 가며 진단 단계를 계산하고 순서 위반을 막는다. 테스트마다 롤백된다.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({DiagnosisStepService.class, PromptEventService.class, BeforeAfterRecordService.class})
class DiagnosisStepServiceTest {

	private static final AttributeSelection SELECTION = new AttributeSelection("[\"length\"]", "{\"length\": \"short\"}",
		DrilldownInputType.FREE_TEXT, "[\"length\", \"format\"]");

	@Autowired
	private DiagnosisStepService diagnosisStepService;

	@Autowired
	private CoachingSessionRepository coachingSessionRepository;

	@Autowired
	private PromptEventRepository promptEventRepository;

	@Autowired
	private BeforeAfterRecordRepository beforeAfterRecordRepository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private EntityManager entityManager;

	private CoachingSession session;

	@BeforeEach
	void 회원과_온보딩_세션을_저장한다() {
		UUID userId = userRepository.saveAndFlush(
			User.createLocal("dohyun@example.com", "$2a$10$hash", "도현", TestJwtConfig.NOW)).getId();
		session = coachingSessionRepository.saveAndFlush(
			CoachingSession.startOnboarding(userId, Domain.MARKETING, "fixed_marketing_001", TestJwtConfig.NOW));
	}

	@Test
	void 아무것도_없으면_STARTED() {
		assertThat(diagnosisStepService.currentStep(session)).isEqualTo(DiagnosisStep.STARTED);
	}

	@Test
	void degraded_첫_입력만_있으면_아직_STARTED다() {
		saveEvent(EventType.INITIAL, 1, true);

		assertThat(diagnosisStepService.currentStep(session)).isEqualTo(DiagnosisStep.STARTED);
	}

	@Test
	void 진단_흐름을_따라_단계가_바뀐다() {
		PromptEvent before = saveEvent(EventType.INITIAL, 1, false);
		assertThat(diagnosisStepService.currentStep(session)).isEqualTo(DiagnosisStep.ANALYZED);

		PromptEvent after = saveEvent(EventType.ASSEMBLED, 2, false);
		BeforeAfterRecord record = beforeAfterRecordRepository.saveAndFlush(BeforeAfterRecord.assembled(session, before,
			after, "After 프롬프트", AfterAuthoredBy.SYSTEM_ASSEMBLED, SELECTION, TestJwtConfig.NOW));
		assertThat(diagnosisStepService.currentStep(session)).isEqualTo(DiagnosisStep.ASSEMBLED);

		record.recordPreference(PreferredSide.AFTER, null, null, "{}");
		beforeAfterRecordRepository.flush();
		assertThat(diagnosisStepService.currentStep(session)).isEqualTo(DiagnosisStep.PREFERRED);
	}

	@Test
	void 지금_단계와_맞으면_통과하고_다르면_SESSION_STATE_INVALID() {
		diagnosisStepService.requireStep(session, DiagnosisStep.STARTED);

		assertSessionStateInvalid(() -> diagnosisStepService.requireStep(session, DiagnosisStep.ANALYZED));
	}

	@Test
	void 첫_입력을_두_번_정상_제출할_수_없다() {
		saveEvent(EventType.INITIAL, 1, false);

		assertSessionStateInvalid(() -> diagnosisStepService.requireStep(session, DiagnosisStep.STARTED));
	}

	@Test
	void 완료된_세션은_어떤_단계도_통과하지_않는다() {
		session.complete(TestJwtConfig.NOW);
		coachingSessionRepository.flush();

		assertThat(session.getStatus()).isEqualTo(SessionStatus.COMPLETED);
		assertThat(session.getCompletedAt()).isEqualTo(TestJwtConfig.NOW);
		assertSessionStateInvalid(() -> diagnosisStepService.requireStep(session, DiagnosisStep.STARTED));
	}

	@Test
	void 완료는_한_번만_할_수_있다() {
		session.complete(TestJwtConfig.NOW);

		assertSessionStateInvalid(() -> session.complete(TestJwtConfig.NOW));
	}

	@Test
	void 진단이_아닌_세션은_진단_단계를_통과하지_않는다() {
		jdbcTemplate.update("UPDATE coaching_sessions SET mode = 'REVIEW' WHERE id = ?", session.getId());
		// SQL로 바꾼 값을 다시 읽도록 JPA가 들고 있는 객체를 비운다
		entityManager.clear();
		CoachingSession review = coachingSessionRepository.findById(session.getId()).orElseThrow();

		assertSessionStateInvalid(() -> diagnosisStepService.requireStep(review, DiagnosisStep.STARTED));
	}

	private PromptEvent saveEvent(EventType eventType, int turn, boolean degraded) {
		Judgement judgement = degraded
			? new Judgement(null, null, "[]", null, null, null, null, true, null, true, 22, "v1.0", "judge-model")
			: new Judgement("{}", "[]", "[]", (short) 6, (short) 3, new BigDecimal("0.500"), Level.LV2, true, null, false,
				22, "v1.0", "judge-model");
		return promptEventRepository.saveAndFlush(PromptEvent.record(session, eventType, turn, "프롬프트", 0, judgement,
			null, TestJwtConfig.NOW));
	}

	private static void assertSessionStateInvalid(ThrowingCallable callable) {
		assertThatThrownBy(callable)
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException) e).getErrorCode())
			.isEqualTo(ErrorCode.SESSION_STATE_INVALID);
	}

}
