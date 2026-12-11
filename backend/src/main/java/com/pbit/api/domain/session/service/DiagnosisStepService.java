package com.pbit.api.domain.session.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pbit.api.domain.event.service.PromptEventService;
import com.pbit.api.domain.record.entity.BeforeAfterRecord;
import com.pbit.api.domain.record.service.BeforeAfterRecordService;
import com.pbit.api.domain.session.entity.CoachingMode;
import com.pbit.api.domain.session.entity.CoachingSession;
import com.pbit.api.domain.session.entity.DiagnosisStep;
import com.pbit.api.global.error.BusinessException;
import com.pbit.api.global.error.ErrorCode;

import lombok.RequiredArgsConstructor;

// 진단 세션의 진행 단계를 저장된 판정·기록으로 계산하고, API가 순서에 맞게 불렸는지 확인한다.
// 진단 API(첫 프롬프트 → After → 선호 → 완료)가 처음에 requireStep을 부른다
@Service
@RequiredArgsConstructor
public class DiagnosisStepService {

	private final PromptEventService promptEventService;
	private final BeforeAfterRecordService beforeAfterRecordService;

	@Transactional(readOnly = true)
	public DiagnosisStep currentStep(CoachingSession session) {
		return beforeAfterRecordService.findBySessionId(session.getId())
			.map(DiagnosisStepService::stepOf)
			.orElseGet(() -> promptEventService.hasJudgedInitial(session.getId())
				? DiagnosisStep.ANALYZED
				: DiagnosisStep.STARTED);
	}

	// 진행 중인 진단 세션이고 지금 단계가 expected일 때만 통과한다. 아니면 SESSION_STATE_INVALID
	@Transactional(readOnly = true)
	public void requireStep(CoachingSession session, DiagnosisStep expected) {
		if (session.getMode() != CoachingMode.DIAGNOSE || !session.isInProgress() || currentStep(session) != expected) {
			throw new BusinessException(ErrorCode.SESSION_STATE_INVALID);
		}
	}

	// B/A 기록이 있으면 After까지 끝난 것이다. 선호까지 저장됐으면 그다음 단계다
	private static DiagnosisStep stepOf(BeforeAfterRecord record) {
		return record.isPreferenceRecorded() ? DiagnosisStep.PREFERRED : DiagnosisStep.ASSEMBLED;
	}

}
