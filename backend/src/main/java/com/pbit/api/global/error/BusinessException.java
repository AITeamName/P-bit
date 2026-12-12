package com.pbit.api.global.error;

import lombok.Getter;

@Getter
public class BusinessException extends RuntimeException {

	private final ErrorCode errorCode;
	private final String userMessage; // null이면 ErrorCode의 기본 문구를 쓴다
	private final Object fallback; // AI 실패 시 대체 결과. 없으면 null
	private final String retryAfter; // Retry-After 헤더 값 (AI_RATE_LIMITED). 없으면 null

	public BusinessException(ErrorCode errorCode) {
		this(errorCode, null, null, null);
	}

	// AI 서버 에러를 옮길 때 사용 (interfaces.md 6.1·6.2)
	public BusinessException(ErrorCode errorCode, String userMessage, Object fallback, String retryAfter) {
		super(errorCode.name());
		this.errorCode = errorCode;
		this.userMessage = userMessage;
		this.fallback = fallback;
		this.retryAfter = retryAfter;
	}

}
