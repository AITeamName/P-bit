package com.pbit.api.domain.record.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import com.pbit.api.domain.event.entity.EventType;
import com.pbit.api.domain.event.entity.Judgement;
import com.pbit.api.domain.event.entity.PromptEvent;
import com.pbit.api.domain.event.repository.PromptEventRepository;
import com.pbit.api.domain.record.entity.AfterAuthoredBy;
import com.pbit.api.domain.record.entity.AttributeSelection;
import com.pbit.api.domain.record.entity.BeforeAfterRecord;
import com.pbit.api.domain.record.entity.DrilldownInputType;
import com.pbit.api.domain.record.entity.PreferredSide;
import com.pbit.api.domain.session.entity.CoachingSession;
import com.pbit.api.domain.session.repository.CoachingSessionRepository;
import com.pbit.api.domain.user.entity.Domain;
import com.pbit.api.domain.user.entity.Level;
import com.pbit.api.domain.user.entity.User;
import com.pbit.api.domain.user.repository.UserRepository;
import com.pbit.api.global.error.BusinessException;
import com.pbit.api.global.error.ErrorCode;
import com.pbit.api.support.TestJwtConfig;

import jakarta.persistence.EntityManager;

// 실제 PostgreSQL(Flyway 스키마)에 진단 세션의 B/A 기록을 저장한다. 테스트마다 롤백된다.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class BeforeAfterRecordRepositoryTest {

	private static final String BEFORE = "이번 분기 캠페인 성과 보고서를 작성해줘";
	private static final String AFTER = "이번 분기 캠페인 성과를 핵심만 간단하게 정리한 보고서를 작성해줘.";
	private static final AttributeSelection SELECTION = new AttributeSelection("[\"information_volume\"]",
		"{\"information_volume\": \"brief_only\"}", DrilldownInputType.FREE_TEXT, "[\"length\", \"format\"]");
	private static final String SNAPSHOT = "{\"level\": \"LV2\", \"goodPoints\": [], \"weakPoints\": []}";

	@Autowired
	private BeforeAfterRecordRepository beforeAfterRecordRepository;

	@Autowired
	private PromptEventRepository promptEventRepository;

	@Autowired
	private CoachingSessionRepository coachingSessionRepository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private EntityManager entityManager;

	private CoachingSession session;
	private PromptEvent beforeEvent;
	private PromptEvent afterEvent;

	@BeforeEach
	void 세션과_Before_After_이벤트를_저장한다() {
		UUID userId = userRepository.saveAndFlush(
			User.createLocal("dohyun@example.com", "$2a$10$hash", "도현", TestJwtConfig.NOW)).getId();
		session = coachingSessionRepository.saveAndFlush(
			CoachingSession.startOnboarding(userId, Domain.MARKETING, "fixed_marketing_001", TestJwtConfig.NOW));
		beforeEvent = saveEvent(EventType.INITIAL, 1, BEFORE);
		afterEvent = saveEvent(EventType.ASSEMBLED, 2, AFTER);
	}

	@Test
	void 조립_결과를_저장하면_세션과_Before_이벤트_값이_채워진다() {
		BeforeAfterRecord saved = save(afterEvent, AFTER, AfterAuthoredBy.SYSTEM_ASSEMBLED);

		Map<String, Object> row = jdbcTemplate.queryForMap("SELECT * FROM before_after_records WHERE id = ?", saved.getId());
		assertThat(row.get("session_id")).isEqualTo(session.getId());
		assertThat(row.get("user_id")).isEqualTo(session.getUserId());
		assertThat(row.get("before_event_id")).isEqualTo(beforeEvent.getId());
		assertThat(row.get("after_event_id")).isEqualTo(afterEvent.getId());
		assertThat(row.get("before_prompt_text")).isEqualTo(BEFORE);
		assertThat(row.get("after_prompt_text")).isEqualTo(AFTER);
		assertThat(row.get("after_authored_by")).isEqualTo("SYSTEM_ASSEMBLED");
		assertThat(row.get("drilldown_input_type")).isEqualTo("FREE_TEXT");
		assertThat(row.get("excluded_from_analysis")).isEqualTo(false);
		assertThat(row.get("mode")).isEqualTo("DIAGNOSE");
		assertThat(row.get("domain")).isEqualTo("MARKETING");
		assertThat(row.get("rubric_version")).isEqualTo("v1.0");
		assertThat(row.get("user_preferred_side")).isNull();
		assertThat(row.get("result_snapshot")).isNull();
		assertThat(jdbcTemplate.queryForObject("""
				SELECT selected_attributes = ?::jsonb AND drilldown_values = ?::jsonb AND attribute_option_order = ?::jsonb
				FROM before_after_records WHERE id = ?""", Boolean.class,
			SELECTION.selectedAttributes(), SELECTION.drilldownValues(), SELECTION.attributeOptionOrder(), saved.getId()))
			.isTrue();
	}

	@Test
	void 조립이_실패하면_After_이벤트_없이_분석_제외로_저장된다() {
		BeforeAfterRecord saved = save(null, BEFORE, AfterAuthoredBy.ASSEMBLY_FAILED);

		Map<String, Object> row = jdbcTemplate.queryForMap("SELECT * FROM before_after_records WHERE id = ?", saved.getId());
		assertThat(row.get("after_event_id")).isNull();
		assertThat(row.get("after_prompt_text")).isEqualTo(BEFORE);
		assertThat(row.get("excluded_from_analysis")).isEqualTo(true);
	}

	@Test
	void 답변과_선호_결과를_순서대로_저장한다() {
		BeforeAfterRecord saved = save(afterEvent, AFTER, AfterAuthoredBy.SYSTEM_ASSEMBLED);

		saved.recordAnswers("Before 답변", "After 답변");
		saved.recordPreference(PreferredSide.AFTER, "핵심만 있어서 읽기 쉬워요", "간결함 선호", SNAPSHOT);
		beforeAfterRecordRepository.flush();
		entityManager.clear();

		BeforeAfterRecord found = beforeAfterRecordRepository.findById(saved.getId()).orElseThrow();
		assertThat(found.getAnswerBefore()).isEqualTo("Before 답변");
		assertThat(found.getAnswerAfter()).isEqualTo("After 답변");
		assertThat(found.getUserPreferredSide()).isEqualTo(PreferredSide.AFTER);
		assertThat(found.getAxis3ReasonText()).isEqualTo("핵심만 있어서 읽기 쉬워요");
		assertThat(found.getReasonSummary()).isEqualTo("간결함 선호");
		assertThat(found.isPreferenceRecorded()).isTrue();
		assertThat(jdbcTemplate.queryForObject("SELECT result_snapshot = ?::jsonb FROM before_after_records WHERE id = ?",
			Boolean.class, SNAPSHOT, saved.getId())).isTrue();
	}

	@Test
	void 결과_스냅샷은_한_번_저장하면_바꿀_수_없다() {
		BeforeAfterRecord saved = save(afterEvent, AFTER, AfterAuthoredBy.SYSTEM_ASSEMBLED);
		saved.recordPreference(PreferredSide.AFTER, "이유", "요약", SNAPSHOT);

		assertSessionStateInvalid(() -> saved.recordPreference(PreferredSide.BEFORE, "다른 이유", "다른 요약", "{}"));
		assertThat(saved.getResultSnapshot()).isEqualTo(SNAPSHOT);
		assertThat(saved.getUserPreferredSide()).isEqualTo(PreferredSide.AFTER);
	}

	@Test
	void 답변은_한_번만_채울_수_있다() {
		BeforeAfterRecord saved = save(afterEvent, AFTER, AfterAuthoredBy.SYSTEM_ASSEMBLED);
		saved.recordAnswers("Before 답변", "After 답변");

		assertSessionStateInvalid(() -> saved.recordAnswers("다른 답변", "다른 답변"));
	}

	@Test
	void 세션당_한_건만_저장된다() {
		save(afterEvent, AFTER, AfterAuthoredBy.SYSTEM_ASSEMBLED);

		assertThatThrownBy(() -> save(afterEvent, AFTER, AfterAuthoredBy.SYSTEM_ASSEMBLED))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void 조립_성공인데_After_이벤트가_없으면_저장하지_않는다() {
		assertInternalError(() -> assemble(beforeEvent, null, AfterAuthoredBy.SYSTEM_ASSEMBLED));
	}

	@Test
	void 조립_실패인데_After_이벤트가_있으면_저장하지_않는다() {
		assertInternalError(() -> assemble(beforeEvent, afterEvent, AfterAuthoredBy.ASSEMBLY_FAILED));
	}

	@Test
	void 사용자_재작성은_진단_조립_결과로_저장하지_않는다() {
		assertInternalError(() -> assemble(beforeEvent, afterEvent, AfterAuthoredBy.USER_REWRITTEN));
	}

	@Test
	void Before가_첫_입력이_아니면_저장하지_않는다() {
		assertInternalError(() -> assemble(afterEvent, afterEvent, AfterAuthoredBy.SYSTEM_ASSEMBLED));
	}

	@Test
	void Before가_다른_세션의_이벤트면_저장하지_않는다() {
		CoachingSession other = coachingSessionRepository.saveAndFlush(CoachingSession.startOnboarding(session.getUserId(),
			Domain.MARKETING, "fixed_marketing_001", TestJwtConfig.NOW));

		assertInternalError(() -> BeforeAfterRecord.assembled(other, beforeEvent, null, BEFORE,
			AfterAuthoredBy.ASSEMBLY_FAILED, SELECTION, TestJwtConfig.NOW));
	}

	private BeforeAfterRecord assemble(PromptEvent before, PromptEvent after, AfterAuthoredBy authoredBy) {
		return BeforeAfterRecord.assembled(session, before, after, AFTER, authoredBy, SELECTION, TestJwtConfig.NOW);
	}

	private BeforeAfterRecord save(PromptEvent after, String afterText, AfterAuthoredBy authoredBy) {
		return beforeAfterRecordRepository.saveAndFlush(BeforeAfterRecord.assembled(session, beforeEvent, after, afterText,
			authoredBy, SELECTION, TestJwtConfig.NOW));
	}

	private PromptEvent saveEvent(EventType eventType, int turn, String promptText) {
		Judgement judgement = new Judgement("{}", "[]", "[]", (short) 6, (short) 2, new BigDecimal("0.333"), Level.LV2,
			true, null, false, promptText.length(), "v1.0", "judge-model");
		return promptEventRepository.saveAndFlush(PromptEvent.record(session, eventType, turn, promptText, 0, judgement,
			null, TestJwtConfig.NOW));
	}

	private static void assertInternalError(ThrowingCallable callable) {
		assertThatThrownBy(callable)
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException) e).getErrorCode())
			.isEqualTo(ErrorCode.INTERNAL_ERROR);
	}

	private static void assertSessionStateInvalid(ThrowingCallable callable) {
		assertThatThrownBy(callable)
			.isInstanceOf(BusinessException.class)
			.extracting(e -> ((BusinessException) e).getErrorCode())
			.isEqualTo(ErrorCode.SESSION_STATE_INVALID);
	}

}
