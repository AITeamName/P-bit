package com.pbit.api.domain.record.entity;

// 진단에서 사용자가 고른 속성과 드릴다운 값. JSON 값은 원문 그대로 저장한다
public record AttributeSelection(
	String selectedAttributes,
	String drilldownValues,
	DrilldownInputType drilldownInputType,
	String attributeOptionOrder
) {
}
