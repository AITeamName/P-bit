package com.pbit.api.infra.ai.dto.request;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pbit.api.infra.ai.dto.AiEnums.Domain;
import com.pbit.api.infra.ai.dto.AiEnums.Mode;

import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

// POST /v1/assemble/after 요청 (interfaces.md 3.4). 진단 전용
// element_flags_before는 요소 키 → 충족 여부(bool) 맵이다. 요소 키는 AI 응답 그대로 쓴다 (interfaces.md 7.1)
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AssembleAfterRequest(
		Mode mode,
		Domain domain,
		String beforePromptText,
		List<String> selectedAttributes,
		Map<String, String> drilldownValues,
		Map<String, Boolean> elementFlagsBefore,
		boolean generateAnswers
) {
}
