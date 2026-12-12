package com.pbit.api.infra.ai.dto.response;

import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

// POST /v1/ambiguity/check 응답 (interfaces.md 3.12)
// clarity가 false면 드릴다운 자유 입력을 모호한 값으로 보고 충족에서 제외한다
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record AmbiguityCheckResponse(
		Meta meta,
		AiAmbiguity ambiguity,
		boolean clarity
) {

	@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
	public record Meta(String requestId, String rubricVersion) {
	}

}
