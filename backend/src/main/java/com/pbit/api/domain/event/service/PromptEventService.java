package com.pbit.api.domain.event.service;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pbit.api.domain.event.entity.EventType;
import com.pbit.api.domain.event.repository.PromptEventRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class PromptEventService {

	private final PromptEventRepository promptEventRepository;

	// 정상 판정(degraded 아님)된 첫 입력이 있는지
	@Transactional(readOnly = true)
	public boolean hasJudgedInitial(UUID sessionId) {
		return promptEventRepository.existsBySessionIdAndEventTypeAndDegradedFalse(sessionId, EventType.INITIAL);
	}

}
