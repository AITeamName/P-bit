package com.pbit.api.domain.event.entity;

import java.time.Instant;
import java.util.UUID;

import com.pbit.api.domain.session.entity.CoachingSession;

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

// 코칭받은 요소 1건. 이후 회차에서 스스로 쓰는지로 전이율을 계산한다
@Entity
@Table(name = "coached_elements")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CoachedElement {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "user_id", nullable = false, updatable = false)
	private UUID userId;

	@Column(name = "session_id", nullable = false, updatable = false)
	private UUID sessionId;

	// AI 응답의 요소 키 그대로 (purpose · audience · length · format · persona · clarity)
	@Column(nullable = false, updatable = false, length = 30)
	private String element;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 10)
	private CoachingSource source;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	private CoachedElement(CoachingSession session, String element, CoachingSource source, Instant now) {
		this.userId = session.getUserId();
		this.sessionId = session.getId();
		this.element = element;
		this.source = source;
		this.createdAt = now;
	}

	public static CoachedElement record(CoachingSession session, String element, CoachingSource source, Instant now) {
		return new CoachedElement(session, element, source, now);
	}

}
