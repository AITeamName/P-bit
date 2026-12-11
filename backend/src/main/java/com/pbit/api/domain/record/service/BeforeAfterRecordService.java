package com.pbit.api.domain.record.service;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pbit.api.domain.record.entity.BeforeAfterRecord;
import com.pbit.api.domain.record.repository.BeforeAfterRecordRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class BeforeAfterRecordService {

	private final BeforeAfterRecordRepository beforeAfterRecordRepository;

	@Transactional(readOnly = true)
	public Optional<BeforeAfterRecord> findBySessionId(UUID sessionId) {
		return beforeAfterRecordRepository.findBySessionId(sessionId);
	}

}
