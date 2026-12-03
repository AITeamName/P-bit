package com.pbit.api.global.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizedClientRepository;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;

import lombok.RequiredArgsConstructor;

// Google 로그인 시작·콜백 주소만 맡는 체인. 나머지 API는 SecurityConfig(JWT)가 맡는다.
// Google에 다녀오는 동안의 요청 정보(state 등)만 세션에 잠깐 두고, 핸들러가 끝날 때 세션을 지운다
@Configuration
@RequiredArgsConstructor
public class OAuth2SecurityConfig {

	private final AuthenticationSuccessHandler oAuthSuccessHandler;
	private final AuthenticationFailureHandler oAuthFailureHandler;

	@Bean
	@Order(1)
	SecurityFilterChain oAuth2SecurityFilterChain(HttpSecurity http) throws Exception {
		return http
				.securityMatcher("/oauth2/authorization/**", "/login/oauth2/code/**")
				.csrf(AbstractHttpConfigurer::disable)
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
				.oauth2Login(oauth -> oauth
						// 기본값은 Google 토큰을 서버 메모리에 계속 쌓아 둔다. 세션에 두어 세션과 함께 지운다
						.authorizedClientRepository(new HttpSessionOAuth2AuthorizedClientRepository())
						.successHandler(oAuthSuccessHandler)
						.failureHandler(oAuthFailureHandler))
				.build();
	}

}
