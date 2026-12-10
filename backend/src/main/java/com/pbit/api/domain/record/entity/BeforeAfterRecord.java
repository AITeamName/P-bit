package com.pbit.api.domain.record.entity;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.pbit.api.domain.event.entity.EventType;
import com.pbit.api.domain.event.entity.PromptEvent;
import com.pbit.api.domain.session.entity.CoachingMode;
import com.pbit.api.domain.session.entity.CoachingSession;
import com.pbit.api.domain.user.entity.Domain;
import com.pbit.api.global.error.BusinessException;
import com.pbit.api.global.error.ErrorCode;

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

// 세션당 1건. After 조립 → 답변 → 선호·결과 순서로 채워진다.
// 프롬프트·결과는 저장 당시 스냅샷이다. 다시 볼 때 재채점하지 않고, 결과는 한 번 저장하면 바꾸지 않는다 (erd.md 1장)
@Entity
@Table(name = "before_after_records")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BeforeAfterRecord {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(name = "session_id", nullable = false, unique = true, updatable = false)
	private UUID sessionId;

	@Column(name = "user_id", nullable = false, updatable = false)
	private UUID userId;

	// 첫 입력(INITIAL) 이벤트
	@Column(name = "before_event_id", nullable = false, updatable = false)
	private Long beforeEventId;

	// 조립된 After 이벤트. 조립 실패면 null
	@Column(name = "after_event_id", updatable = false)
	private Long afterEventId;

	@Column(name = "before_prompt_text", nullable = false, updatable = false, columnDefinition = "text")
	private String beforePromptText;

	@Column(name = "after_prompt_text", updatable = false, columnDefinition = "text")
	private String afterPromptText;

	@Enumerated(EnumType.STRING)
	@Column(name = "after_authored_by", nullable = false, updatable = false, length = 20)
	private AfterAuthoredBy afterAuthoredBy;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "selected_attributes", updatable = false, columnDefinition = "jsonb")
	private String selectedAttributes;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "drilldown_values", updatable = false, columnDefinition = "jsonb")
	private String drilldownValues;

	@Enumerated(EnumType.STRING)
	@Column(name = "drilldown_input_type", updatable = false, length = 10)
	private DrilldownInputType drilldownInputType;

	// 화면에 보여준 보기 순서 (순서 효과 보정용)
	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "attribute_option_order", updatable = false, columnDefinition = "jsonb")
	private String attributeOptionOrder;

	// 답변 생성이 실패하면 null로 두고 재시도에서 채운다
	@Column(name = "answer_before", columnDefinition = "text")
	private String answerBefore;

	@Column(name = "answer_after", columnDefinition = "text")
	private String answerAfter;

	@Enumerated(EnumType.STRING)
	@Column(name = "user_preferred_side", length = 6)
	private PreferredSide userPreferredSide;

	// 선택 이유 원문 (축3 로깅)
	@Column(name = "axis3_reason_text", columnDefinition = "text")
	private String axis3ReasonText;

	@Column(name = "reason_summary", columnDefinition = "text")
	private String reasonSummary;

	// 레벨·잘한 점·아쉬운 점·체크리스트. 한 번 저장하면 바꾸지 않는다
	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "result_snapshot", columnDefinition = "jsonb")
	private String resultSnapshot;

	// 조립 실패 등 Before/After 비교 분석에서 뺄 기록. 목록에는 그대로 보인다
	@Column(name = "excluded_from_analysis", nullable = false, updatable = false)
	private boolean excludedFromAnalysis;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 12)
	private CoachingMode mode;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 20)
	private Domain domain;

	@Column(name = "rubric_version", nullable = false, updatable = false, length = 20)
	private String rubricVersion;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	private BeforeAfterRecord(CoachingSession session, PromptEvent beforeEvent, PromptEvent afterEvent, String afterPromptText,
			AfterAuthoredBy afterAuthoredBy, AttributeSelection selection, Instant now) {
		this.sessionId = session.getId();
		this.userId = session.getUserId();
		this.beforeEventId = beforeEvent.getId();
		this.afterEventId = afterEvent == null ? null : afterEvent.getId();
		this.beforePromptText = beforeEvent.getPromptText();
		this.afterPromptText = afterPromptText;
		this.afterAuthoredBy = afterAuthoredBy;
		this.selectedAttributes = selection.selectedAttributes();
		this.drilldownValues = selection.drilldownValues();
		this.drilldownInputType = selection.drilldownInputType();
		this.attributeOptionOrder = selection.attributeOptionOrder();
		this.excludedFromAnalysis = afterAuthoredBy == AfterAuthoredBy.ASSEMBLY_FAILED;
		this.mode = session.getMode();
		this.domain = session.getDomain();
		this.rubricVersion = beforeEvent.getRubricVersion();
		this.createdAt = now;
	}

	// 진단 After 조립 결과. 조립이 실패했으면 afterEvent는 null이고 afterPromptText에 Before가 그대로 온다.
	// Before는 같은 세션의 첫 입력(INITIAL)이고, 조립 성공이면 After 이벤트가 있고 실패면 없다 (erd.md 4.8, system-design.md 5.1).
	// 맞지 않는 값이 오면 서버 코드의 잘못이다
	public static BeforeAfterRecord assembled(CoachingSession session, PromptEvent beforeEvent, PromptEvent afterEvent,
			String afterPromptText, AfterAuthoredBy afterAuthoredBy, AttributeSelection selection, Instant now) {
		boolean failed = afterAuthoredBy == AfterAuthoredBy.ASSEMBLY_FAILED;
		if (afterAuthoredBy == AfterAuthoredBy.USER_REWRITTEN || failed != (afterEvent == null)
				|| beforeEvent.getEventType() != EventType.INITIAL
				|| !beforeEvent.getSessionId().equals(session.getId())) {
			throw new BusinessException(ErrorCode.INTERNAL_ERROR);
		}
		return new BeforeAfterRecord(session, beforeEvent, afterEvent, afterPromptText, afterAuthoredBy, selection, now);
	}

	// 답변 생성 결과. 이미 답변이 있으면 다시 채우지 않는다
	public void recordAnswers(String answerBefore, String answerAfter) {
		if (this.answerBefore != null || this.answerAfter != null) {
			throw new BusinessException(ErrorCode.SESSION_STATE_INVALID);
		}
		this.answerBefore = answerBefore;
		this.answerAfter = answerAfter;
	}

	// 선호·이유·결과. 한 번만 저장할 수 있다 (재채점 금지)
	public void recordPreference(PreferredSide preferredSide, String axis3ReasonText, String reasonSummary,
			String resultSnapshot) {
		if (this.userPreferredSide != null || this.resultSnapshot != null) {
			throw new BusinessException(ErrorCode.SESSION_STATE_INVALID);
		}
		this.userPreferredSide = preferredSide;
		this.axis3ReasonText = axis3ReasonText;
		this.reasonSummary = reasonSummary;
		this.resultSnapshot = resultSnapshot;
	}

	public boolean isPreferenceRecorded() {
		return userPreferredSide != null;
	}

}
