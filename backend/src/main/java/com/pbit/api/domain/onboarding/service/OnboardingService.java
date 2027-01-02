package com.pbit.api.domain.onboarding.service;

import java.util.UUID;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.pbit.api.domain.onboarding.dto.request.OnboardingStartRequest;
import com.pbit.api.domain.onboarding.dto.response.OnboardingStartResponse;
import com.pbit.api.domain.session.service.CoachingSessionService;
import com.pbit.api.domain.session.service.OnboardingSessionResult;
import com.pbit.api.domain.user.entity.Domain;
import com.pbit.api.domain.user.service.UserService;
import com.pbit.api.global.error.BusinessException;
import com.pbit.api.global.error.ErrorCode;
import com.pbit.api.infra.ai.AiClient;
import com.pbit.api.infra.ai.dto.AiEnums;
import com.pbit.api.infra.ai.dto.response.TaskResponse;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

// 온보딩 시작: 회원 선택값 저장 + 온보딩 진단 세션 생성(또는 재사용) + 도메인별 고정 과제 전달.
// AI 서버 호출은 DB 트랜잭션 밖에서 하고, 결과를 받은 뒤 짧은 트랜잭션으로 저장한다 (backend/AGENTS.md 계층 규칙)
@Slf4j
@Service
@RequiredArgsConstructor
public class OnboardingService {

	private static final int TASK_ID_MAX = 64; // coaching_sessions.task_id VARCHAR(64)

	private final UserService userService;
	private final CoachingSessionService coachingSessionService;
	private final AiClient aiClient;
	private final TransactionTemplate transactionTemplate;

	public OnboardingStartResult start(UUID userId, OnboardingStartRequest request) {
		Domain domain = request.domain();

		// 1. 이미 마친 회원은 AI 서버를 부르기 전에 거절한다
		userService.requireOnboardingNotCompleted(userId);

		// 2. 고정 과제 조회 (트랜잭션 밖)
		TaskResponse.Task task = fetchTask(domain);

		// 3. 저장 (짧은 트랜잭션). 회원 행을 먼저 잠가서 같은 회원의 동시 요청이 세션을 두 개 만들지 않게 한다.
		//    잠근 뒤 완료 여부를 다시 확인하므로, 1과 3 사이에 온보딩이 끝났어도 409가 난다
		//    진행 중이던 세션을 다른 요청(진단 API)이 그 사이 바꿨으면 덮어쓰지 않고 409로 돌려보낸다
		OnboardingSessionResult session;
		try {
			session = transactionTemplate.execute(status -> {
				userService.chooseOnboardingProfile(userId, domain, request.selfReportedLevel());
				return coachingSessionService.startOnboarding(userId, domain, task.taskId());
			});
		} catch (OptimisticLockingFailureException e) {
			log.warn("Onboarding session changed concurrently: userId={}", userId);
			throw new BusinessException(ErrorCode.SESSION_STATE_INVALID);
		}

		return new OnboardingStartResult(OnboardingStartResponse.of(session.sessionId(), domain, task), session.resumed());
	}

	private TaskResponse.Task fetchTask(Domain domain) {
		TaskResponse response = aiClient.getTask(AiEnums.Domain.valueOf(domain.name()));
		TaskResponse.Task task = response == null ? null : response.task();
		// 과제 없이 세션을 만들면 이후 진단을 진행할 수 없으므로 계약 위반으로 처리한다 (KAN-90 결정: 계약과 다른 응답은 INTERNAL_ERROR)
		if (task == null || task.taskId() == null || task.taskId().isBlank() || task.taskId().length() > TASK_ID_MAX
				|| task.situation() == null || task.situation().isBlank()) {
			log.error("AI task response does not match the contract: domain={}, taskId={}", domain,
					task == null ? null : task.taskId());
			throw new BusinessException(ErrorCode.INTERNAL_ERROR);
		}
		return task;
	}

}
