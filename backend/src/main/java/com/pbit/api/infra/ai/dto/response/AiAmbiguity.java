package com.pbit.api.infra.ai.dto.response;

import java.util.List;

import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

// 모호표현 검출 결과. /v1/analyze·/v1/ambiguity/check·에러 fallback이 같은 구조를 쓴다 (interfaces.md 3.12 hits 규칙)
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record AiAmbiguity(
		List<Hit> hits,
		List<String> matchedRules
) {

	// start·end는 코드포인트 기준, end는 포함하지 않는다
	public record Hit(String text, int start, int end, String rule) {
	}

}
