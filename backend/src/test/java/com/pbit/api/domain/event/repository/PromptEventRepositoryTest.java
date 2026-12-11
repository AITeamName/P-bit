package com.pbit.api.domain.event.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import com.pbit.api.domain.event.entity.CoachedElement;
import com.pbit.api.domain.event.entity.CoachingSource;
import com.pbit.api.domain.event.entity.EventType;
import com.pbit.api.domain.event.entity.Judgement;
import com.pbit.api.domain.event.entity.PromptEvent;
import com.pbit.api.domain.session.entity.CoachingSession;
import com.pbit.api.domain.session.repository.CoachingSessionRepository;
import com.pbit.api.domain.user.entity.Domain;
import com.pbit.api.domain.user.entity.Level;
import com.pbit.api.domain.user.entity.User;
import com.pbit.api.domain.user.repository.UserRepository;
import com.pbit.api.support.TestJwtConfig;

import jakarta.persistence.EntityManager;

// 실제 PostgreSQL(Flyway 스키마)에 저장해 JSONB·숫자·NOT NULL 매핑을 확인한다. 테스트마다 롤백된다.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class PromptEventRepositoryTest {

	private static final String ELEMENT_FLAGS = """
			{"purpose": {"present": true, "spans": [{"start": 0, "end": 22, "evidence": "이번 분기 캠페인 성과 보고서를 작성해줘"}]},
			 "audience": {"present": false, "spans": []}}""";
	private static final String SPAN_LABELS = "[{\"start\": 0, \"end\": 22, \"labels\": [\"purpose\"]}]";
	private static final String AMBIGUITY_HITS = "[]";
	private static final UUID REQUEST_ID = UUID.fromString("7c1e0000-0000-0000-0000-000000000001");

	@Autowired
	private PromptEventRepository promptEventRepository;

	@Autowired
	private CoachedElementRepository coachedElementRepository;

	@Autowired
	private CoachingSessionRepository coachingSessionRepository;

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
	void 판정_결과를_저장하면_세션_값이_복사되고_JSON은_원문_그대로_저장된다() {
		PromptEvent saved = save(judged("v1.0"));

		Map<String, Object> row = jdbcTemplate.queryForMap("SELECT * FROM prompt_events WHERE id = ?", saved.getId());
		assertThat(row.get("event_uuid")).isEqualTo(saved.getEventUuid());
		assertThat(row.get("session_id")).isEqualTo(session.getId());
		assertThat(row.get("user_id")).isEqualTo(session.getUserId());
		assertThat(row.get("event_type")).isEqualTo("INITIAL");
		assertThat(row.get("turn")).isEqualTo(1);
		assertThat(row.get("prompt_text")).isEqualTo("이번 분기 캠페인 성과 보고서를 작성해줘");
		assertThat(row.get("prompt_char_len")).isEqualTo(22);
		// smallint는 JDBC가 Integer로 돌려준다
		assertThat(row.get("element_set_size")).isEqualTo(6);
		assertThat(row.get("fulfilled_count")).isEqualTo(2);
		assertThat(row.get("fulfillment_rate")).isEqualTo(new BigDecimal("0.333"));
		assertThat(row.get("measured_level")).isEqualTo("LV2");
		assertThat(row.get("level_mutable")).isEqualTo(true);
		assertThat(row.get("axis2_score")).isEqualTo(61);
		assertThat(row.get("degraded")).isEqualTo(false);
		assertThat(row.get("mode")).isEqualTo("DIAGNOSE");
		assertThat(row.get("channel")).isEqualTo("WEB");
		assertThat(row.get("domain")).isEqualTo("MARKETING");
		assertThat(row.get("task_id")).isEqualTo("fixed_marketing_001");
		assertThat(row.get("rubric_version")).isEqualTo("v1.0");
		assertThat(row.get("judge_model")).isEqualTo("judge-model");
		assertThat(row.get("language")).isEqualTo("ko");
		assertThat(row.get("request_id")).isEqualTo(REQUEST_ID);

		// jsonb는 공백·키 순서를 정규화하므로 문자열이 아니라 JSON 값으로 비교한다
		assertThat(jdbcTemplate.queryForObject("""
				SELECT element_flags = ?::jsonb AND span_labels = ?::jsonb AND ambiguity_hits = ?::jsonb
				FROM prompt_events WHERE id = ?""", Boolean.class, ELEMENT_FLAGS, SPAN_LABELS, AMBIGUITY_HITS, saved.getId()))
			.isTrue();
	}

	@Test
	void 저장한_JSON을_다시_읽으면_같은_JSON이다() {
		PromptEvent saved = save(judged("v1.0"));
		entityManager.clear();

		PromptEvent found = promptEventRepository.findById(saved.getId()).orElseThrow();
		assertThat(jdbcTemplate.queryForObject("SELECT ?::jsonb = ?::jsonb", Boolean.class, found.getElementFlags(), ELEMENT_FLAGS))
			.isTrue();
		assertThat(found.getFulfillmentRate()).isEqualByComparingTo("0.333");
		assertThat(found.getMeasuredLevel()).isEqualTo(Level.LV2);
	}

	@Test
	void degraded면_요소_판정과_레벨이_비어도_저장된다() {
		Judgement degraded = new Judgement(null, null, AMBIGUITY_HITS, null, null, null, null, false, null, true, 22,
			"v1.0", "judge-model");

		PromptEvent saved = save(degraded);

		Map<String, Object> row = jdbcTemplate.queryForMap("SELECT * FROM prompt_events WHERE id = ?", saved.getId());
		assertThat(row.get("degraded")).isEqualTo(true);
		assertThat(row.get("element_flags")).isNull();
		assertThat(row.get("fulfillment_rate")).isNull();
		assertThat(row.get("measured_level")).isNull();
	}

	@Test
	void 루브릭_버전이_없으면_저장할_수_없다() {
		assertThatThrownBy(() -> save(judged(null))).isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void DB도_도메인이_NULL인_것을_막는다() {
		PromptEvent saved = save(judged("v1.0"));

		assertThatThrownBy(() -> jdbcTemplate.update("UPDATE prompt_events SET domain = NULL WHERE id = ?", saved.getId()))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void DB도_언어가_NULL인_것을_막는다() {
		PromptEvent saved = save(judged("v1.0"));

		assertThatThrownBy(() -> jdbcTemplate.update("UPDATE prompt_events SET language = NULL WHERE id = ?", saved.getId()))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void 코칭받은_요소를_세션의_회원으로_저장한다() {
		CoachedElement saved = coachedElementRepository.saveAndFlush(
			CoachedElement.record(session, "length", CoachingSource.ATTRIBUTE, TestJwtConfig.NOW));

		Map<String, Object> row = jdbcTemplate.queryForMap("SELECT * FROM coached_elements WHERE id = ?", saved.getId());
		assertThat(row.get("user_id")).isEqualTo(session.getUserId());
		assertThat(row.get("session_id")).isEqualTo(session.getId());
		assertThat(row.get("element")).isEqualTo("length");
		assertThat(row.get("source")).isEqualTo("ATTRIBUTE");
	}

	private PromptEvent save(Judgement judgement) {
		return promptEventRepository.saveAndFlush(PromptEvent.record(session, EventType.INITIAL, 1,
			"이번 분기 캠페인 성과 보고서를 작성해줘", 0, judgement, REQUEST_ID, TestJwtConfig.NOW));
	}

	private static Judgement judged(String rubricVersion) {
		return new Judgement(ELEMENT_FLAGS, SPAN_LABELS, AMBIGUITY_HITS, (short) 6, (short) 2, new BigDecimal("0.333"),
			Level.LV2, true, (short) 61, false, 22, rubricVersion, "judge-model");
	}

}
