package com.pbit.api.infra.ai.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

// app.ai.* 설정 (docs/ops/env.md 1절, interfaces.md 4.1·5.1)
// 주소·토큰이 비어 있어도 서버는 뜬다. 호출할 때 AI_UNAVAILABLE로 처리한다 (AI 연동 전 환경 대비)
@ConfigurationProperties(prefix = "app.ai")
public record AiProperties(
		String baseUrl,
		String internalToken,
		Duration connectTimeout,
		Duration readTimeout
) {

	private static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(3);
	private static final Duration DEFAULT_READ_TIMEOUT = Duration.ofSeconds(35);

	public AiProperties {
		connectTimeout = connectTimeout != null ? connectTimeout : DEFAULT_CONNECT_TIMEOUT;
		readTimeout = readTimeout != null ? readTimeout : DEFAULT_READ_TIMEOUT;
	}

	public boolean isConfigured() {
		return StringUtils.hasText(baseUrl) && StringUtils.hasText(internalToken);
	}

}
