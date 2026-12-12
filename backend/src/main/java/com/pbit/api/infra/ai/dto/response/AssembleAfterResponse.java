package com.pbit.api.infra.ai.dto.response;

import java.util.List;

import com.pbit.api.infra.ai.dto.AiEnums.AfterAuthoredBy;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

// POST /v1/assemble/after 응답 (interfaces.md 3.4)
// element_flags_after는 DB JSONB에 원문 그대로 저장하므로 JsonNode로 받는다. JSON null은 Java null로 바꾼다
// 답변 생성이 실패하면 answers는 null이고 meta.warnings에 ANSWER_GENERATION_FAILED가 들어 있다
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record AssembleAfterResponse(
		Meta meta,
		String afterPromptText,
		AfterAuthoredBy afterAuthoredBy,
		JsonNode elementFlagsAfter,
		ConstraintCheck constraintCheck,
		Answers answers
) {

	public AssembleAfterResponse {
		elementFlagsAfter = AiJson.nullIfJsonNull(elementFlagsAfter);
	}

	@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
	public record Meta(
			String requestId,
			String rubricVersion,
			Integer assemblyRetry,
			List<String> warnings
	) {
	}

	@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
	public record ConstraintCheck(
			boolean passed,
			List<String> addedElements,
			String rule
	) {
	}

	public record Answers(String before, String after) {
	}

}
