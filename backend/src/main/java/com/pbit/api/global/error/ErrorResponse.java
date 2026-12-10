package com.pbit.api.global.error;

import java.util.List;

import org.slf4j.MDC;

import com.pbit.api.global.logging.RequestIdFilter;

public record ErrorResponse(Error error, Object fallback) {

	public record Error(
			String code,
			String userMessage,
			boolean retryable,
			String requestId,
			List<FieldError> fieldErrors
	) {
	}

	public record FieldError(String field, String reason) {
	}

	public static ErrorResponse of(ErrorCode errorCode) {
		return of(errorCode, List.of());
	}

	public static ErrorResponse of(ErrorCode errorCode, List<FieldError> fieldErrors) {
		return of(errorCode, fieldErrors, null, null);
	}

	// userMessage가 null이면 ErrorCode의 기본 문구를 쓴다
	public static ErrorResponse of(ErrorCode errorCode, String userMessage, Object fallback) {
		return of(errorCode, List.of(), userMessage, fallback);
	}

	private static ErrorResponse of(ErrorCode errorCode, List<FieldError> fieldErrors, String userMessage, Object fallback) {
		Error error = new Error(
				errorCode.name(),
				userMessage != null ? userMessage : errorCode.getUserMessage(),
				errorCode.isRetryable(),
				MDC.get(RequestIdFilter.MDC_KEY),
				fieldErrors
		);
		return new ErrorResponse(error, fallback);
	}

}
