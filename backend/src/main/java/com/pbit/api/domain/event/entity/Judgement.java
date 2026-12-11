package com.pbit.api.domain.event.entity;

import java.math.BigDecimal;

import com.pbit.api.domain.user.entity.Level;

// AI 서버 판정 결과 중 이벤트에 저장하는 값. 표기 변환(snake_case·소문자 → enum)은 AI 연동 계층에서 끝난 상태로 들어온다.
// JSON 값(elementFlags 등)은 AI 응답 원문 그대로다 (interfaces.md 7.1).
// degraded면 elementFlags·fulfilledCount·fulfillmentRate·measuredLevel이 null이다 (model-design.md 1.10)
public record Judgement(
	String elementFlags,
	String spanLabels,
	String ambiguityHits,
	Short elementSetSize,
	Short fulfilledCount,
	BigDecimal fulfillmentRate,
	Level measuredLevel,
	boolean levelMutable,
	Short axis2Score,
	boolean degraded,
	int promptCharLen,
	String rubricVersion,
	String judgeModel
) {
}
