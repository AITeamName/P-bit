package com.pbit.api.domain.session.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.pbit.api.domain.session.entity.CoachingSession;
import com.pbit.api.domain.session.entity.SessionStatus;

public interface CoachingSessionRepository extends JpaRepository<CoachingSession, UUID> {

	// 회원의 온보딩 진단 세션 중 status인 것 (보통 0~1개)
	List<CoachingSession> findByUserIdAndOnboardingTrueAndStatus(UUID userId, SessionStatus status);

}
