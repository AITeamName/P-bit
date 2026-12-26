package com.pbit.api.domain.term.entity;

// 가입 약관은 SERVICE · PRIVACY · AGE_14 (모두 필수). MARKETING은 시행 종료돼 목록에 나오지 않는다 (V5, KAN-110).
// 종료된 약관도 기존 회원의 동의 기록이 남아 있어 값을 지우지 않는다
public enum TermCode {
	SERVICE,
	PRIVACY,
	AGE_14,
	MARKETING
}
