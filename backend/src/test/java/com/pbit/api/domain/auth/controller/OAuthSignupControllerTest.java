package com.pbit.api.domain.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.pbit.api.domain.auth.service.OAuthExchangeService;
import com.pbit.api.domain.auth.service.OAuthSignupService;
import com.pbit.api.domain.auth.service.SignupResult;
import com.pbit.api.global.config.CorsConfig;
import com.pbit.api.global.config.SecurityConfig;
import com.pbit.api.global.error.BusinessException;
import com.pbit.api.global.error.ErrorCode;
import com.pbit.api.global.error.ErrorResponseWriter;
import com.pbit.api.support.TestCookieConfig;
import com.pbit.api.support.TestJwtConfig;

import jakarta.servlet.http.Cookie;

// POST /auth/oauth/signup 웹 계층: 요청 검증, 201 응답, 쿠키 발급·삭제, 에러 코드 → HTTP 상태. 서비스는 목이다.
@WebMvcTest(controllers = OAuthController.class)
@Import({SecurityConfig.class, CorsConfig.class, ErrorResponseWriter.class, TestJwtConfig.class, TestCookieConfig.class})
class OAuthSignupControllerTest {

	private static final UUID USER_ID = UUID.fromString("5b1c0000-0000-0000-0000-000000000001");
	private static final String VALID_BODY = """
			{
			  "signupToken": "my-token",
			  "nickname": "도현",
			  "agreements": [
			    { "termCode": "SERVICE", "agreed": true },
			    { "termCode": "PRIVACY", "agreed": true }
			  ]
			}
			""";

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private OAuthSignupService oAuthSignupService;

	// OAuthController 생성에 필요. 이 테스트에서는 쓰지 않는다
	@MockitoBean
	private OAuthExchangeService oAuthExchangeService;

	@Test
	void 가입에_성공하면_201과_토큰_본문_refresh_쿠키를_주고_브라우저_쿠키를_지운다() throws Exception {
		given(oAuthSignupService.signup(any(), eq("browser-key")))
			.willReturn(new SignupResult(USER_ID, "access.jwt", 1800, false, "raw-refresh"));

		List<String> cookies = signup(VALID_BODY)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.userId").value(USER_ID.toString()))
			.andExpect(jsonPath("$.accessToken").value("access.jwt"))
			.andExpect(jsonPath("$.expiresIn").value(1800))
			.andExpect(jsonPath("$.onboardingCompleted").value(false))
			// refresh 토큰 원문은 본문에 없고 쿠키로만 나간다
			.andExpect(jsonPath("$.refreshToken").doesNotExist())
			.andReturn().getResponse().getHeaders(HttpHeaders.SET_COOKIE);

		assertThat(cookies).hasSize(2);
		assertThat(cookies).anySatisfy(cookie -> assertThat(cookie)
			.contains("refresh_token=raw-refresh", "Path=/api/v1/auth", "HttpOnly", "SameSite=Lax", "Max-Age=1209600"));
		assertThat(cookies).anySatisfy(cookie -> assertThat(cookie)
			.contains("oauth_browser=", "Path=/api/v1/auth/oauth", "Max-Age=0"));
	}

	@Test
	void 브라우저_쿠키가_없으면_null로_서비스에_넘긴다() throws Exception {
		given(oAuthSignupService.signup(any(), isNull())).willThrow(new BusinessException(ErrorCode.SIGNUP_TOKEN_INVALID));

		mockMvc.perform(post("/api/v1/auth/oauth/signup").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("SIGNUP_TOKEN_INVALID"));
	}

	@Test
	void 값이_비거나_형식이_틀리면_400이고_서비스를_호출하지_않는다() throws Exception {
		signup("""
				{ "signupToken": " ", "nickname": "도" }
				""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
			.andExpect(jsonPath("$.error.fieldErrors[*].field", hasItem("signupToken")))
			.andExpect(jsonPath("$.error.fieldErrors[*].field", hasItem("nickname")))
			.andExpect(jsonPath("$.error.fieldErrors[*].field", hasItem("agreements")));
		verify(oAuthSignupService, never()).signup(any(), any());
	}

	@Test
	void 닉네임_20자는_통과하고_21자는_400() throws Exception {
		given(oAuthSignupService.signup(any(), any()))
			.willReturn(new SignupResult(USER_ID, "access.jwt", 1800, false, "raw-refresh"));

		for (String letter : new String[] {"가", "😀"}) {
			signup(VALID_BODY.replace("도현", letter.repeat(20)))
			.andExpect(status().isCreated());
		}
		clearInvocations(oAuthSignupService);

		for (String letter : new String[] {"가", "😀"}) {
			signup(VALID_BODY.replace("도현", letter.repeat(21)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.fieldErrors[0].field").value("nickname"))
			.andExpect(jsonPath("$.error.fieldErrors[0].reason").value("2~20자로 입력해주세요"));
		}
		verify(oAuthSignupService, never()).signup(any(), any());
	}

	@Test
	void 같은_약관_코드가_중복되면_400() throws Exception {
		signup(VALID_BODY.replace("PRIVACY", "SERVICE"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.fieldErrors[0].field").value("agreements"));
	}

	@Test
	void 서비스_에러_코드는_명세의_HTTP_상태로_응답하고_쿠키를_주지_않는다() throws Exception {
		assertServiceError(ErrorCode.REQUIRED_TERMS_NOT_AGREED, 400);
		assertServiceError(ErrorCode.SIGNUP_TOKEN_INVALID, 401);
		assertServiceError(ErrorCode.EMAIL_DUPLICATED, 409);
		assertServiceError(ErrorCode.NICKNAME_DUPLICATED, 409);
	}

	private void assertServiceError(ErrorCode errorCode, int status) throws Exception {
		willThrow(new BusinessException(errorCode)).given(oAuthSignupService).signup(any(), any());

		signup(VALID_BODY)
			.andExpect(status().is(status))
			.andExpect(jsonPath("$.error.code").value(errorCode.name()))
			.andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
	}

	private ResultActions signup(String body) throws Exception {
		return mockMvc.perform(post("/api/v1/auth/oauth/signup").contentType(MediaType.APPLICATION_JSON).content(body)
			.cookie(new Cookie("oauth_browser", "browser-key")));
	}

}
