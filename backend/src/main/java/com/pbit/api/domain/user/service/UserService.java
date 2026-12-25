package com.pbit.api.domain.user.service;

import com.pbit.api.domain.user.dto.response.UserMeResponse;
import com.pbit.api.domain.user.entity.Domain;
import com.pbit.api.domain.user.entity.SelfReportedLevel;
import com.pbit.api.domain.user.entity.User;
import com.pbit.api.domain.user.repository.UserRepository;
import com.pbit.api.global.error.BusinessException;
import com.pbit.api.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

@Service
@Transactional
@RequiredArgsConstructor
public class UserService {

	private final UserRepository userRepository;
	private final Clock clock;

	@Transactional(readOnly = true)
	public UserMeResponse getUserMe(UUID userId) {

		return UserMeResponse.from(findActive(userId));
	}

	// 온보딩을 시작할 수 있는 회원인지 확인한다. AI 서버를 부르기 전에 빨리 거절하려고 쓴다
	@Transactional(readOnly = true)
	public void requireOnboardingNotCompleted(UUID userId) {
		User user = findActive(userId);
		if (user.isOnboardingCompleted()) {
			throw new BusinessException(ErrorCode.ONBOARDING_ALREADY_COMPLETED);
		}
	}

	// 회원 행을 잠그고 온보딩 선택값을 저장한다. 잠금은 호출한 트랜잭션이 끝날 때 풀린다.
	// 같은 회원의 온보딩 시작이 동시에 와도 세션 처리가 한 번에 하나씩 일어나게 한다 (OnboardingService)
	// 바깥 트랜잭션이 없으면 잠금이 바로 풀리고 변경 감지도 일어나지 않으므로, 트랜잭션 밖에서 부르면 바로 실패시킨다
	@Transactional(propagation = Propagation.MANDATORY)
	public void chooseOnboardingProfile(UUID userId, Domain domain, SelfReportedLevel selfReportedLevel) {
		User user = userRepository.findByIdForUpdate(userId)
				.filter(found -> !found.isDeleted())
				.orElseThrow(() -> new BusinessException(ErrorCode.TOKEN_INVALID));
		user.chooseOnboardingProfile(domain, selfReportedLevel, Instant.now(clock));
	}

	private User findActive(UUID userId) {
		return userRepository.findById(userId)
				.filter(found -> !found.isDeleted())
				.orElseThrow(() -> new BusinessException(ErrorCode.TOKEN_INVALID));
	}
}
