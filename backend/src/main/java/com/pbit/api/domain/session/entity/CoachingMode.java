package com.pbit.api.domain.session.entity;

// 코칭 흐름의 종류. 레벨은 DIAGNOSE에서만 바뀐다
public enum CoachingMode {
	// 진단
	DIAGNOSE,
	// 점검
	REVIEW,
	// 연습
	RETROSPECT
}
