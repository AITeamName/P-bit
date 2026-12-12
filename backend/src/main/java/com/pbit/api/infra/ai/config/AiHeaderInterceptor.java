package com.pbit.api.infra.ai.config;

import java.io.IOException;

import org.slf4j.MDC;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

import com.pbit.api.global.logging.RequestIdFilter;

import lombok.RequiredArgsConstructor;

// 모든 AI 서버 요청에 내부 헤더를 붙인다 (interfaces.md 5.1)
// Idempotency-Key는 요청마다 다르므로 AiClient가 호출할 때 붙인다
@RequiredArgsConstructor
class AiHeaderInterceptor implements ClientHttpRequestInterceptor {

	static final String INTERNAL_TOKEN_HEADER = "X-Internal-Token";

	private final String internalToken;

	@Override
	public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
			throws IOException {
		request.getHeaders().set(INTERNAL_TOKEN_HEADER, internalToken);
		String requestId = MDC.get(RequestIdFilter.MDC_KEY);
		if (requestId != null) {
			request.getHeaders().set(RequestIdFilter.HEADER, requestId);
		}
		return execution.execute(request, body);
	}

}
