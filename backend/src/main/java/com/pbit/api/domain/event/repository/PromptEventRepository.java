package com.pbit.api.domain.event.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.pbit.api.domain.event.entity.PromptEvent;

public interface PromptEventRepository extends JpaRepository<PromptEvent, Long> {
}
