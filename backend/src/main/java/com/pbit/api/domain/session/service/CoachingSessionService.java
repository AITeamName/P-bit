package com.pbit.api.domain.session.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pbit.api.domain.session.entity.CoachingSession;
import com.pbit.api.domain.session.entity.SessionStatus;
import com.pbit.api.domain.session.repository.CoachingSessionRepository;
import com.pbit.api.domain.user.entity.Domain;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CoachingSessionService {

	private final CoachingSessionRepository coachingSessionRepository;
	private final Clock clock;

	// 진행 중인 온보딩 세션이 같은 도메인·같은 과제면 이어 쓰고, 아니면 이탈 처리한 뒤 새로 만든다.
	// 같은 회원의 동시 온보딩 시작은 호출하는 쪽이 회원 행 잠금으로 막는다 (OnboardingService).
	// 진단 API가 그 사이 세션을 바꿨으면 이탈 처리 반영에서 ObjectOptimisticLockingFailureException이 난다 (CoachingSession.version)
	@Transactional
	public OnboardingSessionResult startOnboarding(UUID userId, Domain domain, String taskId) {
		List<CoachingSession> inProgress =
				coachingSessionRepository.findByUserIdAndOnboardingTrueAndStatus(userId, SessionStatus.IN_PROGRESS);

		// 조건이 맞는 첫 세션만 이어 쓰고 나머지는 모두 이탈로 바꾼다. 진행 중 온보딩 세션이 2개 이상 남지 않게 한다
		CoachingSession reusable = null;
		boolean abandoned = false;
		for (CoachingSession session : inProgress) {
			if (reusable == null && session.getDomain() == domain && taskId.equals(session.getTaskId())) {
				reusable = session;
			} else {
				session.abandon();
				abandoned = true;
			}
		}
		// 이탈 처리를 바로 반영해 충돌을 이 메서드 안에서 드러낸다
		if (abandoned) {
			coachingSessionRepository.flush();
		}
		if (reusable != null) {
			return new OnboardingSessionResult(reusable.getId(), true);
		}

		Instant now = Instant.now(clock);
		CoachingSession created = coachingSessionRepository.save(CoachingSession.startOnboarding(userId, domain, taskId, now));
		return new OnboardingSessionResult(created.getId(), false);
	}

}
