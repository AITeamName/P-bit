package com.pbit.api.domain.session.service;

import java.util.UUID;

// 온보딩 세션을 새로 만들었는지(resumed=false), 진행 중이던 세션을 이어 쓰는지(resumed=true)
public record OnboardingSessionResult(UUID sessionId, boolean resumed) {
}
