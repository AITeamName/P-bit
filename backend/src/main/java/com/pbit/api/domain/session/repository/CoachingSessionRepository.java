package com.pbit.api.domain.session.repository;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.pbit.api.domain.session.entity.CoachingSession;

public interface CoachingSessionRepository extends JpaRepository<CoachingSession, UUID> {
}
