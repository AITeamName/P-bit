package com.pbit.api.domain.onboarding.service;

import com.pbit.api.domain.onboarding.dto.response.OnboardingStartResponse;

// 컨트롤러가 상태 코드를 고르는 데 쓴다. 새 세션이면 201, 이어 쓰는 세션이면 200
public record OnboardingStartResult(OnboardingStartResponse response, boolean resumed) {
}
