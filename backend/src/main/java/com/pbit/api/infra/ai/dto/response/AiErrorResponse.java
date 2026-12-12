package com.pbit.api.infra.ai.dto.response;

import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

// AI 서버 에러 봉투 (interfaces.md 3.10)
// message는 개발자용이라 Spring 로그에만 남기고 프론트로 보내지 않는다 (interfaces.md 6.1)
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record AiErrorResponse(
		Error error,
		Fallback fallback
) {

	@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
	public record Error(
			String code,
			String message,
			String userMessage,
			Boolean retryable,
			String requestId,
			String rubricVersion
	) {
	}

	// 코드로 계산한 값만 담는다. 레벨·충족률은 없다
	@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
	public record Fallback(
			AiAmbiguity ambiguity,
			Metrics metrics
	) {

		@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
		public record Metrics(Integer promptCharLen, Integer revisionCount) {
		}

	}

}
