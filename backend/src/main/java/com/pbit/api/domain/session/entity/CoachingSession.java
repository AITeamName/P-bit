package com.pbit.api.domain.session.entity;

import java.time.Instant;
import java.util.UUID;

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
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

// 코칭 흐름 1회. 진단의 진행 단계는 컬럼에 두지 않고 저장된 이벤트·기록으로 판단한다
@Entity
@Table(name = "coaching_sessions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CoachingSession {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(name = "user_id", nullable = false, updatable = false)
	private UUID userId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 12)
	private CoachingMode mode;

	@Column(name = "is_onboarding", nullable = false, updatable = false)
	private boolean onboarding;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 10)
	private Channel channel;

	// 세션을 시작할 때의 도메인. 회원이 나중에 바꿔도 따라 바뀌지 않는다
	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 20)
	private Domain domain;

	// 고정 과제·연습 상황 ID. 점검은 null
	@Column(name = "task_id", updatable = false, length = 64)
	private String taskId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 12)
	private SessionStatus status;

	// 점검 라운드·연습 빈칸 진행. 값을 바꾸는 기능은 점검·연습 이슈에서 만든다
	@Column(name = "current_round", nullable = false)
	private int currentRound;

	// 연습 주제 요소 (진단 → 연습 연결). 값을 바꾸는 기능은 연습 이슈에서 만든다
	@Column(name = "focus_element", length = 30)
	private String focusElement;

	// 첫 판정 전에는 null
	@Column(name = "rubric_version", length = 20)
	private String rubricVersion;

	@Column(nullable = false, updatable = false, length = 5)
	private String language;

	@Column(name = "started_at", nullable = false, updatable = false)
	private Instant startedAt;

	@Column(name = "completed_at")
	private Instant completedAt;

	// 낙관적 잠금. 읽은 뒤 다른 요청이 이 세션을 바꿨으면 나중 쓰기가 덮어쓰지 않고 실패한다.
	// 세션 행을 바꾸지 않고 이벤트·기록만 저장하는 쓰기는 이것으로 잡히지 않는다.
	// 그런 경로는 세션을 OPTIMISTIC_FORCE_INCREMENT로 잠가 버전을 올린다
	@Version
	@Column(nullable = false)
	private long version;

	private CoachingSession(UUID userId, CoachingMode mode, boolean onboarding, Channel channel, Domain domain, String taskId,
			Instant now) {
		this.userId = userId;
		this.mode = mode;
		this.onboarding = onboarding;
		this.channel = channel;
		this.domain = domain;
		this.taskId = taskId;
		this.status = SessionStatus.IN_PROGRESS;
		this.currentRound = 0;
		this.language = "ko";
		this.startedAt = now;
	}

	// 웹 온보딩 진단
	public static CoachingSession startOnboarding(UUID userId, Domain domain, String taskId, Instant now) {
		return new CoachingSession(userId, CoachingMode.DIAGNOSE, true, Channel.WEB, domain, taskId, now);
	}

	public boolean isInProgress() {
		return status == SessionStatus.IN_PROGRESS;
	}

	// 진행 중인 세션만 완료할 수 있다
	public void complete(Instant now) {
		if (!isInProgress()) {
			throw new BusinessException(ErrorCode.SESSION_STATE_INVALID);
		}
		this.status = SessionStatus.COMPLETED;
		this.completedAt = now;
	}

	// 중간 이탈. 진행 중인 세션만 바꿀 수 있다. 이탈 세션의 이벤트·기록은 지우지 않고 남긴다
	public void abandon() {
		if (!isInProgress()) {
			throw new BusinessException(ErrorCode.SESSION_STATE_INVALID);
		}
		this.status = SessionStatus.ABANDONED;
	}

	// 첫 판정에서만 기록한다. 이후 판정의 버전은 이벤트마다 남는다
	public void recordRubricVersion(String rubricVersion) {
		if (this.rubricVersion == null) {
			this.rubricVersion = rubricVersion;
		}
	}

}
