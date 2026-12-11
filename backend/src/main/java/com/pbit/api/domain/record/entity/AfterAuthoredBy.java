package com.pbit.api.domain.record.entity;

// After 프롬프트를 누가 썼는지. 섞으면 반영도 분석이 무의미해진다 (system-design.md 5.2)
public enum AfterAuthoredBy {
	// 진단에서 시스템이 조립
	SYSTEM_ASSEMBLED,
	// 점검에서 사용자가 재작성
	USER_REWRITTEN,
	// 조립 제약 위반으로 조립 포기. After에 Before가 그대로 들어 있다
	ASSEMBLY_FAILED
}
