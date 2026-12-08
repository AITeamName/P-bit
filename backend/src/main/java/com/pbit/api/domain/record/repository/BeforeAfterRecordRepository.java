package com.pbit.api.domain.record.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.pbit.api.domain.record.entity.BeforeAfterRecord;

public interface BeforeAfterRecordRepository extends JpaRepository<BeforeAfterRecord, UUID> {

	Optional<BeforeAfterRecord> findBySessionId(UUID sessionId);

}
