package com.pbit.api.infra.ai.dto.request;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pbit.api.infra.ai.dto.AiEnums.Channel;
import com.pbit.api.infra.ai.dto.AiEnums.Domain;
import com.pbit.api.infra.ai.dto.AiEnums.DrilldownInputType;
import com.pbit.api.infra.ai.dto.AiEnums.Language;
import com.pbit.api.infra.ai.dto.AiEnums.Mode;
import com.pbit.api.infra.ai.dto.AiEnums.SelfReportedLevel;

import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

// POST /v1/analyze 요청 (interfaces.md 3.3)
// request_id는 본문에 넣지 않는다. X-Request-Id 헤더가 기준이다 (interfaces.md 5.1, 9장 논의 사항 1)
// 값이 없는(null) 선택 필드는 보내지 않는다
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AnalyzeRequest(
		Mode mode,
		Channel channel,
		Domain domain,
		String taskId,
		Integer turn,
		Language language,
		String promptText,
		List<String> selectedAttributes,
		Map<String, String> drilldownValues,
		DrilldownInputType drilldownInputType,
		Integer revisionCount,
		SelfReportedLevel selfReportedLevel
) {
}
