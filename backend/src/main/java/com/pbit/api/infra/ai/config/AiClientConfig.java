package com.pbit.api.infra.ai.config;

import java.net.http.HttpClient;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

// AI 서버 호출용 RestClient. 연결 3s · 응답 35s (interfaces.md 4.1)
// Boot 4는 RestClient.Builder 자동 설정이 별도 starter라, 의존성을 늘리지 않고 RestClient.builder()로 만든다
@Configuration
public class AiClientConfig {

	@Bean
	public RestClient aiRestClient(AiProperties properties) {
		HttpClient httpClient = HttpClient.newBuilder()
				.connectTimeout(properties.connectTimeout())
				.build();
		JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
		requestFactory.setReadTimeout(properties.readTimeout());

		RestClient.Builder aiBuilder = RestClient.builder()
				.requestFactory(requestFactory)
				.requestInterceptor(new AiHeaderInterceptor(properties.internalToken()));
		if (properties.baseUrl() != null && !properties.baseUrl().isBlank()) {
			aiBuilder.baseUrl(properties.baseUrl());
		}
		return aiBuilder.build();
	}

}
