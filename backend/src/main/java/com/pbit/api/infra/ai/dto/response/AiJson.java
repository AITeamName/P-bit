package com.pbit.api.infra.ai.dto.response;

import tools.jackson.databind.JsonNode;

// AI 응답 DTO가 같이 쓰는 JsonNode 처리
final class AiJson {

	private AiJson() {
	}

	// Jackson은 JSON null을 JsonNode 필드에 null이 아니라 NullNode로 넣는다. 저장·판단을 null 하나로 맞춘다
	static JsonNode nullIfJsonNull(JsonNode node) {
		return node == null || node.isNull() ? null : node;
	}

}
