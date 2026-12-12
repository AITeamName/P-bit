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
		return aiRestClientBuilder(properties).build();
	}

	// 빈과 같은 설정의 Builder. 테스트에서 Mock 서버를 붙일 때도 쓴다
	public static RestClient.Builder aiRestClientBuilder(AiProperties properties) {
		HttpClient httpClient = HttpClient.newBuilder()
				.connectTimeout(properties.connectTimeout())
				.build();
		JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
		requestFactory.setReadTimeout(properties.readTimeout());

		RestClient.Builder builder = RestClient.builder()
				.requestFactory(requestFactory)
				.requestInterceptor(new AiHeaderInterceptor(properties.internalToken()));
		if (properties.baseUrl() != null && !properties.baseUrl().isBlank()) {
			builder.baseUrl(properties.baseUrl());
		}
		return builder;
	}

}
