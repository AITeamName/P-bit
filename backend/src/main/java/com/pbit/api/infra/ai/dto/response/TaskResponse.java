package com.pbit.api.infra.ai.dto.response;

import com.pbit.api.infra.ai.dto.AiEnums.Domain;

import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

// GET /v1/tasks/{domain} 응답 (interfaces.md 3.14, BE 제안 — LLM 확인 전). 형식이 바뀌면 이 DTO만 고친다
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record TaskResponse(
		Meta meta,
		Domain domain,
		Task task
) {

	@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
	public record Meta(String requestId, String rubricVersion) {
	}

	@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
	public record Task(String taskId, String title, String description) {
	}

}
