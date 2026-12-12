package com.pbit.api.infra.ai.dto.response;

import java.util.List;

import com.pbit.api.infra.ai.dto.AiEnums.MeasuredLevel;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

// POST /v1/analyze 응답 (interfaces.md 3.3)
// elements·span_labels는 DB JSONB에 응답 원문 그대로 저장하므로 해석하지 않고 JsonNode로 받는다 (interfaces.md 7.1)
// degraded면 elements·level·fulfillment_rate·fulfilled_count가 null이다
// JSON null은 JsonNode 필드에 NullNode로 들어오므로 Java null로 바꾼다 (DB에 JSON null이 아니라 SQL NULL로 저장되게)
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record AnalyzeResponse(
		Meta meta,
		JsonNode elements,
		JsonNode spanLabels,
		AiAmbiguity ambiguity,
		Metrics metrics,
		Level level,
		Copy copy,
		AxisLogging axisLogging
) {

	public AnalyzeResponse {
		elements = AiJson.nullIfJsonNull(elements);
		spanLabels = AiJson.nullIfJsonNull(spanLabels);
	}

	public boolean degraded() {
		return meta != null && meta.degraded();
	}

	@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
	public record Meta(
			String requestId,
			String rubricVersion,
			String judgeModel,
			Integer elementSetSize,
			boolean degraded,
			List<String> warnings,
			Integer latencyMs
	) {
	}

	@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
	public record Metrics(
			Double fulfillmentRate,
			Integer fulfilledCount,
			Integer elementSetSize,
			Integer promptCharLen,
			Integer revisionCount
	) {
	}

	// mutable이 false면 이 레벨로 사용자 레벨을 덮어쓰지 않는다 (diagnose일 때만 true)
	@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
	public record Level(
			MeasuredLevel measuredLevel,
			String levelLabel,
			String gateBasis,
			String nextLevelThreshold,
			boolean mutable
	) {
	}

	// good_points·weak_points는 항목 구조가 명세에 없어 원문(JsonNode)으로 받는다
	@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
	public record Copy(
			String probe,
			List<String> attributeOptions,
			JsonNode goodPoints,
			JsonNode weakPoints
	) {

		public Copy {
			goodPoints = AiJson.nullIfJsonNull(goodPoints);
			weakPoints = AiJson.nullIfJsonNull(weakPoints);
		}

	}

	// 저장만 한다. 화면에 수치로 노출하지 않는다
	@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
	public record AxisLogging(
			Integer axis2SpecificityScore,
			String axis3ReasonText
	) {
	}

}
