package com.pbit.api.domain.onboarding.dto.response;

import java.util.UUID;

import com.pbit.api.domain.session.entity.CoachingMode;
import com.pbit.api.domain.user.entity.Domain;
import com.pbit.api.infra.ai.dto.response.TaskResponse;

import io.swagger.v3.oas.annotations.media.Schema;

// 응답 형식은 Notion API 명세서 > 엔드포인트 > 온보딩 시작을 따른다
public record OnboardingStartResponse(
	@Schema(description = "온보딩 진단 세션 ID. 이후 진단 API에 넘긴다")
	UUID sessionId,

	@Schema(description = "모드. 온보딩은 DIAGNOSE 고정", example = "DIAGNOSE")
	CoachingMode mode,

	@Schema(description = "온보딩 여부. true 고정", example = "true")
	boolean isOnboarding,

	@Schema(description = "레벨 산출 가능 여부. ETC면 false", example = "true")
	boolean levelAvailable,

	@Schema(description = "도메인별 고정 과제")
	Task task
) {

	public record Task(
		@Schema(description = "고정 과제 ID", example = "fixed_marketing_001") String taskId,
		@Schema(description = "상황 문구. 화면에 그대로 보여 준다") String situation
	) {
	}

	public static OnboardingStartResponse of(UUID sessionId, Domain domain, TaskResponse.Task task) {
		return new OnboardingStartResponse(sessionId, CoachingMode.DIAGNOSE, true, domain != Domain.ETC,
				new Task(task.taskId(), task.situation()));
	}

}
