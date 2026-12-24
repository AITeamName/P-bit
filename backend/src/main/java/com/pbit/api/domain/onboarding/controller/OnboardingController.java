package com.pbit.api.domain.onboarding.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.pbit.api.domain.onboarding.dto.request.OnboardingStartRequest;
import com.pbit.api.domain.onboarding.dto.response.OnboardingStartResponse;
import com.pbit.api.domain.onboarding.service.OnboardingService;
import com.pbit.api.domain.onboarding.service.OnboardingStartResult;
import com.pbit.api.global.auth.AuthUser;
import com.pbit.api.global.error.ErrorResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Tag(name = "온보딩", description = "웹 온보딩 진단")
@RestController
@RequestMapping("/api/v1/onboarding")
@RequiredArgsConstructor
public class OnboardingController {

	private final OnboardingService onboardingService;

	@Operation(summary = "온보딩 시작", description = "AI 사용 목적·자기신고 레벨을 저장하고 온보딩 진단 세션과 도메인별 고정 과제를 돌려준다 "
		+ "(WEB-ONB-00, WEB-ONB-001). 진행 중인 온보딩 세션이 같은 목적이면 그 세션을 이어 쓰고(200), "
		+ "목적을 바꿨으면 이전 세션을 이탈 처리하고 새로 만든다(201)")
	@ApiResponse(responseCode = "201", description = "새 온보딩 세션 생성")
	@ApiResponse(responseCode = "200", description = "진행 중이던 온보딩 세션 재사용")
	@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR 목적·레벨 누락, 모르는 값, ETC(아직 받지 않음)",
		content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "TOKEN_EXPIRED 토큰 만료 / TOKEN_INVALID 토큰 없음·위조·탈퇴 회원",
		content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "409", description = "ONBOARDING_ALREADY_COMPLETED 이미 온보딩을 마친 회원 / SESSION_STATE_INVALID 진행 중이던 세션이 다른 요청으로 바뀜",
		content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "429", description = "AI_RATE_LIMITED AI 서버 사용량 한도 초과 (Retry-After 헤더)",
		content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "500", description = "INTERNAL_ERROR AI 서버 과제 응답이 계약과 다름",
		content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "503", description = "AI_UNAVAILABLE AI 서버 연결 실패·점검 중",
		content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@PostMapping
	public ResponseEntity<OnboardingStartResponse> start(@AuthenticationPrincipal AuthUser authUser,
			@Valid @RequestBody OnboardingStartRequest request) {
		// 사용자 ID는 요청 값이 아니라 토큰에서만 꺼낸다
		OnboardingStartResult result = onboardingService.start(authUser.userId(), request);
		HttpStatus status = result.resumed() ? HttpStatus.OK : HttpStatus.CREATED;
		return ResponseEntity.status(status).body(result.response());
	}

}
