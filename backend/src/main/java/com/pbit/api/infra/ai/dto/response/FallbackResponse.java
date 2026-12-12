package com.pbit.api.infra.ai.dto.response;

import java.util.List;

// 프론트로 보내는 에러 응답 fallback (api.md 3.3). AI 서버 fallback을 camelCase로만 바꾼 것이다
public record FallbackResponse(
		Ambiguity ambiguity,
		Metrics metrics
) {

	public record Ambiguity(List<AiAmbiguity.Hit> hits, List<String> matchedRules) {
	}

	public record Metrics(Integer promptCharLen, Integer revisionCount) {
	}

	public static FallbackResponse from(AiErrorResponse.Fallback fallback) {
		if (fallback == null) {
			return null;
		}
		AiAmbiguity ambiguity = fallback.ambiguity();
		AiErrorResponse.Fallback.Metrics metrics = fallback.metrics();
		return new FallbackResponse(
				ambiguity == null ? null : new Ambiguity(ambiguity.hits(), ambiguity.matchedRules()),
				metrics == null ? null : new Metrics(metrics.promptCharLen(), metrics.revisionCount())
		);
	}

}
