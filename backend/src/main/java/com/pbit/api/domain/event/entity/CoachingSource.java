package com.pbit.api.domain.event.entity;

// 어느 모드에서 코칭받은 요소인지 (전이율 계산, model-design.md 4.6)
public enum CoachingSource {
	// 진단 속성 선택
	ATTRIBUTE,
	// 점검 질문
	PROBE,
	// 연습 빈칸
	PRACTICE
}
