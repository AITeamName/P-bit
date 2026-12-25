package com.pbit.api.domain.onboarding.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.pbit.api.domain.onboarding.dto.request.OnboardingStartRequest;
import com.pbit.api.domain.onboarding.dto.response.OnboardingStartResponse;
import com.pbit.api.domain.onboarding.service.OnboardingService;
import com.pbit.api.domain.onboarding.service.OnboardingStartResult;
import com.pbit.api.domain.session.entity.CoachingMode;
import com.pbit.api.domain.user.entity.Domain;
import com.pbit.api.domain.user.entity.SelfReportedLevel;
import com.pbit.api.global.config.CorsConfig;
import com.pbit.api.global.config.SecurityConfig;
import com.pbit.api.global.error.BusinessException;
import com.pbit.api.global.error.ErrorCode;
import com.pbit.api.global.error.ErrorResponseWriter;
import com.pbit.api.support.TestJwtConfig;

// POST /onboarding 웹 계층: 요청 검증, 상태 코드(201·200), 토큰의 userId 사용, 에러 응답. 서비스는 목이다.
@WebMvcTest(controllers = OnboardingController.class)
@Import({SecurityConfig.class, CorsConfig.class, ErrorResponseWriter.class, TestJwtConfig.class})
class OnboardingControllerTest {

	private static final UUID USER_ID = UUID.fromString("5b1c0000-0000-0000-0000-000000000001");
	private static final UUID SESSION_ID = UUID.fromString("0a7e0000-0000-0000-0000-000000000001");
	private static final String URL = "/api/v1/onboarding";
	private static final OnboardingStartResponse RESPONSE = new OnboardingStartResponse(SESSION_ID,
			CoachingMode.DIAGNOSE, true, true, new OnboardingStartResponse.Task("fixed_marketing_001", "상황 문구"));

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private OnboardingService onboardingService;

	@Test
	void 새_세션이면_201과_세션_ID_과제를_응답한다() throws Exception {
		given(onboardingService.start(eq(USER_ID), any())).willReturn(new OnboardingStartResult(RESPONSE, false));

		mockMvc.perform(authorized(body("MARKETING", "INTERMEDIATE")))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.sessionId").value(SESSION_ID.toString()))
				.andExpect(jsonPath("$.mode").value("DIAGNOSE"))
				.andExpect(jsonPath("$.isOnboarding").value(true))
				.andExpect(jsonPath("$.levelAvailable").value(true))
				.andExpect(jsonPath("$.task.taskId").value("fixed_marketing_001"))
				.andExpect(jsonPath("$.task.situation").value("상황 문구"))
				.andExpect(jsonPath("$.onboarding").doesNotExist());
		verify(onboardingService).start(USER_ID,
				new OnboardingStartRequest(Domain.MARKETING, SelfReportedLevel.INTERMEDIATE));
	}

	@Test
	void 진행_중이던_세션을_이어_쓰면_200() throws Exception {
		given(onboardingService.start(eq(USER_ID), any())).willReturn(new OnboardingStartResult(RESPONSE, true));

		mockMvc.perform(authorized(body("MARKETING", "INTERMEDIATE")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.sessionId").value(SESSION_ID.toString()));
	}

	@Test
	void ETC_도메인은_400_VALIDATION_ERROR이고_서비스를_호출하지_않는다() throws Exception {
		mockMvc.perform(authorized(body("ETC", "BEGINNER")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.error.fieldErrors[0].field").value("domain"));
		verify(onboardingService, never()).start(any(), any());
	}

	@Test
	void 목적이나_레벨이_없으면_400_VALIDATION_ERROR() throws Exception {
		mockMvc.perform(authorized("{}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
				.andExpect(jsonPath("$.error.fieldErrors.length()").value(2));
		verify(onboardingService, never()).start(any(), any());
	}

	@Test
	void 모르는_코드값이면_400_VALIDATION_ERROR() throws Exception {
		mockMvc.perform(authorized(body("marketing", "EXPERT")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
		verify(onboardingService, never()).start(any(), any());
	}

	@Test
	void 토큰이_없으면_401_TOKEN_INVALID이고_서비스를_호출하지_않는다() throws Exception {
		mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body("MARKETING", "BEGINNER")))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error.code").value("TOKEN_INVALID"));
		verify(onboardingService, never()).start(any(), any());
	}

	@Test
	void 이미_온보딩을_마쳤으면_409_ONBOARDING_ALREADY_COMPLETED() throws Exception {
		given(onboardingService.start(eq(USER_ID), any()))
				.willThrow(new BusinessException(ErrorCode.ONBOARDING_ALREADY_COMPLETED));

		mockMvc.perform(authorized(body("MARKETING", "BEGINNER")))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.error.code").value("ONBOARDING_ALREADY_COMPLETED"))
				.andExpect(jsonPath("$.error.userMessage").value("이미 온보딩을 마쳤어요."));
	}

	@Test
	void AI_서버_장애면_503_AI_UNAVAILABLE() throws Exception {
		given(onboardingService.start(eq(USER_ID), any())).willThrow(new BusinessException(ErrorCode.AI_UNAVAILABLE));

		mockMvc.perform(authorized(body("CODING", "ADVANCED")))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.error.code").value("AI_UNAVAILABLE"))
				.andExpect(jsonPath("$.error.retryable").value(true));
	}

	private static MockHttpServletRequestBuilder authorized(String body) {
		String token = TestJwtConfig.providerAt(TestJwtConfig.NOW).issueAccessToken(USER_ID, "USER");
		return post(URL).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
				.contentType(MediaType.APPLICATION_JSON).content(body);
	}

	private static String body(String domain, String level) {
		return "{\"domain\":\"%s\",\"selfReportedLevel\":\"%s\"}".formatted(domain, level);
	}

}
