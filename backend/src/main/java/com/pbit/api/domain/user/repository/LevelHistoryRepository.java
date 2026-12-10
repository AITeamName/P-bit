package com.pbit.api.domain.user.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.pbit.api.domain.user.entity.LevelHistory;

public interface LevelHistoryRepository extends JpaRepository<LevelHistory, Long> {
}
