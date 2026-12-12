package com.pbit.api.domain.event.repository;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.pbit.api.domain.event.entity.EventType;
import com.pbit.api.domain.event.entity.PromptEvent;

public interface PromptEventRepository extends JpaRepository<PromptEvent, Long> {

	boolean existsBySessionIdAndEventTypeAndDegradedFalse(UUID sessionId, EventType eventType);

}
