package com.pbit.api.domain.event.entity;

// 판정 1회가 흐름의 어디에서 일어났는지. 세분화율은 INITIAL만 집계한다 (erd.md 6장)
public enum EventType {
	// 되묻기 전 첫 입력 (전 모드)
	INITIAL,
	// 점검 재작성
	REWRITE,
	// 연습 빈칸
	PRACTICE_FILL,
	// 진단에서 시스템이 조립한 After
	ASSEMBLED
}
