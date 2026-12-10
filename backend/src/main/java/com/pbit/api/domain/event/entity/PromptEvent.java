package com.pbit.api.domain.event.entity;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.pbit.api.domain.session.entity.Channel;
import com.pbit.api.domain.session.entity.CoachingMode;
import com.pbit.api.domain.session.entity.CoachingSession;
import com.pbit.api.domain.user.entity.Domain;
import com.pbit.api.domain.user.entity.Level;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

// AI 판정 1회 = 1행. 저장한 뒤에는 바꾸지 않는다 (모든 컬럼 updatable = false).
// prompt_text는 애플리케이션 로그에 남기지 않는다 (backend/AGENTS.md 보안·금지)
@Entity
@Table(name = "prompt_events")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PromptEvent {

	// 내부 ID. 밖으로는 eventUuid만 내보낸다
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "event_uuid", nullable = false, unique = true, updatable = false)
	private UUID eventUuid;

	@Column(name = "session_id", nullable = false, updatable = false)
	private UUID sessionId;

	// 집계용으로 세션에서 복사한다
	@Column(name = "user_id", nullable = false, updatable = false)
	private UUID userId;

	@Enumerated(EnumType.STRING)
	@Column(name = "event_type", nullable = false, updatable = false, length = 15)
	private EventType eventType;

	// 세션 안 순번 (1부터)
	@Column(nullable = false, updatable = false)
	private int turn;

	@Column(name = "prompt_text", nullable = false, updatable = false, columnDefinition = "text")
	private String promptText;

	@Column(name = "prompt_char_len", nullable = false, updatable = false)
	private int promptCharLen;

	@Column(name = "revision_count", nullable = false, updatable = false)
	private int revisionCount;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "element_flags", updatable = false, columnDefinition = "jsonb")
	private String elementFlags;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "span_labels", updatable = false, columnDefinition = "jsonb")
	private String spanLabels;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "ambiguity_hits", updatable = false, columnDefinition = "jsonb")
	private String ambiguityHits;

	@Column(name = "element_set_size", updatable = false)
	private Short elementSetSize;

	@Column(name = "fulfilled_count", updatable = false)
	private Short fulfilledCount;

	@Column(name = "fulfillment_rate", updatable = false, precision = 4, scale = 3)
	private BigDecimal fulfillmentRate;

	@Enumerated(EnumType.STRING)
	@Column(name = "measured_level", updatable = false, length = 5)
	private Level measuredLevel;

	// true일 때만 이 판정으로 회원 레벨을 바꿀 수 있다 (DIAGNOSE만 true)
	@Column(name = "level_mutable", nullable = false, updatable = false)
	private boolean levelMutable;

	// 축2 분해 질. 로깅 전용, 화면에 내보내지 않는다
	@Column(name = "axis2_score", updatable = false)
	private Short axis2Score;

	// AI 요소 판정 실패로 축소된 결과. 성장 그래프·레벨 확정에서 제외한다
	@Column(nullable = false, updatable = false)
	private boolean degraded;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 12)
	private CoachingMode mode;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 10)
	private Channel channel;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 20)
	private Domain domain;

	@Column(name = "task_id", updatable = false, length = 64)
	private String taskId;

	@Column(name = "rubric_version", nullable = false, updatable = false, length = 20)
	private String rubricVersion;

	@Column(name = "judge_model", updatable = false, length = 50)
	private String judgeModel;

	@Column(nullable = false, updatable = false, length = 5)
	private String language;

	// X-Request-Id
	@Column(name = "request_id", updatable = false)
	private UUID requestId;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	private PromptEvent(CoachingSession session, EventType eventType, int turn, String promptText, int revisionCount,
			Judgement judgement, UUID requestId, Instant now) {
		this.eventUuid = UUID.randomUUID();
		this.sessionId = session.getId();
		this.userId = session.getUserId();
		this.eventType = eventType;
		this.turn = turn;
		this.promptText = promptText;
		this.promptCharLen = judgement.promptCharLen();
		this.revisionCount = revisionCount;
		this.elementFlags = judgement.elementFlags();
		this.spanLabels = judgement.spanLabels();
		this.ambiguityHits = judgement.ambiguityHits();
		this.elementSetSize = judgement.elementSetSize();
		this.fulfilledCount = judgement.fulfilledCount();
		this.fulfillmentRate = judgement.fulfillmentRate();
		this.measuredLevel = judgement.measuredLevel();
		this.levelMutable = judgement.levelMutable();
		this.axis2Score = judgement.axis2Score();
		this.degraded = judgement.degraded();
		this.mode = session.getMode();
		this.channel = session.getChannel();
		this.domain = session.getDomain();
		this.taskId = session.getTaskId();
		this.rubricVersion = judgement.rubricVersion();
		this.judgeModel = judgement.judgeModel();
		this.language = session.getLanguage();
		this.requestId = requestId;
		this.createdAt = now;
	}

	// mode·channel·domain·task_id·language는 세션 값을 복사한다 (system-design.md 5.1)
	public static PromptEvent record(CoachingSession session, EventType eventType, int turn, String promptText,
			int revisionCount, Judgement judgement, UUID requestId, Instant now) {
		return new PromptEvent(session, eventType, turn, promptText, revisionCount, judgement, requestId, now);
	}

}
