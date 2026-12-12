package com.pbit.api.infra.ai.dto.request;

import com.pbit.api.infra.ai.dto.AiEnums.Language;

// POST /v1/ambiguity/check 요청 (interfaces.md 3.12). 필드가 한 단어라 표기 변환이 필요 없다
public record AmbiguityCheckRequest(
		String text,
		Language language
) {
}
