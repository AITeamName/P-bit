package com.pbit.api.domain.onboarding.dto.response;

import java.util.UUID;

import com.pbit.api.infra.ai.dto.response.TaskResponse;

import io.swagger.v3.oas.annotations.media.Schema;

public record OnboardingStartResponse(
	@Schema(description = "온보딩 진단 세션 ID. 이후 진단 API에 넘긴다")
	UUID sessionId,

	@Schema(description = "도메인별 고정 과제")
	Task task
) {

	public record Task(
		@Schema(example = "fixed_marketing_001") String taskId,
		@Schema(example = "캠페인 성과 보고서") String title,
		@Schema(description = "화면에 그대로 보여 주는 과제 설명") String description
	) {
	}

	public static OnboardingStartResponse of(UUID sessionId, TaskResponse.Task task) {
		return new OnboardingStartResponse(sessionId, new Task(task.taskId(), task.title(), task.description()));
	}

}
