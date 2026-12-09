package com.pbit.api.domain.user.entity;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.pbit.api.domain.event.entity.EventType;
import com.pbit.api.domain.event.entity.PromptEvent;
import com.pbit.api.domain.session.entity.CoachingSession;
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

// 진단으로 확정한 레벨 1건. 확정할 때 users.current_level도 같은 트랜잭션에서 바꾼다 (erd.md 6장).
// 저장한 뒤에는 바꾸지 않는다
@Entity
@Table(name = "level_histories")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LevelHistory {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "user_id", nullable = false, updatable = false)
	private UUID userId;

	@Column(name = "session_id", nullable = false, updatable = false)
	private UUID sessionId;

	// 레벨의 근거가 된 첫 입력(INITIAL) 이벤트
	@Column(name = "event_id", nullable = false, updatable = false)
	private Long eventId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 5)
	private Level level;

	@Column(name = "fulfillment_rate", nullable = false, updatable = false, precision = 4, scale = 3)
	private BigDecimal fulfillmentRate;

	@Column(name = "is_onboarding", nullable = false, updatable = false)
	private boolean onboarding;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 20)
	private Domain domain;

	@Column(name = "rubric_version", nullable = false, updatable = false, length = 20)
	private String rubricVersion;

	@Column(name = "measured_at", nullable = false, updatable = false)
	private Instant measuredAt;

	private LevelHistory(CoachingSession session, PromptEvent event, Instant now) {
		this.userId = session.getUserId();
		this.sessionId = session.getId();
		this.eventId = event.getId();
		this.level = event.getMeasuredLevel();
		this.fulfillmentRate = event.getFulfillmentRate();
		this.onboarding = session.isOnboarding();
		this.domain = session.getDomain();
		this.rubricVersion = event.getRubricVersion();
		this.measuredAt = now;
	}

	// 같은 세션의 첫 입력(INITIAL)이고, 레벨을 바꿀 수 있는(mutable) 정상 판정일 때만 확정한다 (erd.md 4.9).
	// degraded면 레벨이 없어 확정하지 않는다 (model-design.md 1.10).
	// API 호출 순서는 DiagnosisStepService가 먼저 막으므로, 여기까지 맞지 않는 이벤트가 오면 서버 코드의 잘못이다
	public static LevelHistory confirm(CoachingSession session, PromptEvent event, Instant now) {
		if (event.getEventType() != EventType.INITIAL || !event.isLevelMutable() || event.isDegraded()
				|| event.getMeasuredLevel() == null || event.getFulfillmentRate() == null
				|| !event.getSessionId().equals(session.getId())) {
			throw new BusinessException(ErrorCode.INTERNAL_ERROR);
		}
		return new LevelHistory(session, event, now);
	}

}
