package com.pbit.api.domain.auth.controller;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.pbit.api.domain.auth.dto.request.OAuthExchangeRequest;
import com.pbit.api.domain.auth.dto.request.OAuthSignupRequest;
import com.pbit.api.domain.auth.dto.response.LoginResponse;
import com.pbit.api.domain.auth.dto.response.SignupResponse;
import com.pbit.api.domain.auth.service.LoginResult;
import com.pbit.api.domain.auth.service.OAuthExchangeService;
import com.pbit.api.domain.auth.service.OAuthSignupService;
import com.pbit.api.domain.auth.service.SignupResult;
import com.pbit.api.global.auth.OAuthBrowserCookieFactory;
import com.pbit.api.global.auth.RefreshTokenCookieFactory;
import com.pbit.api.global.error.ErrorResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Tag(name = "Google 로그인", description = "Google 로그인 뒤 토큰 교환·신규 가입. 시작 주소와 302 이동은 api.md 2.5")
@RestController
@RequestMapping("/api/v1/auth/oauth")
@RequiredArgsConstructor
public class OAuthController {

	private final OAuthExchangeService oAuthExchangeService;
	private final OAuthSignupService oAuthSignupService;
	private final RefreshTokenCookieFactory refreshTokenCookieFactory;
	private final OAuthBrowserCookieFactory browserCookieFactory;

	@Operation(summary = "Google 로그인 code 교환", description = "/auth/callback의 code로 토큰 발급 (WEB-AUTH-01). "
		+ "Google 로그인을 한 브라우저의 oauth_browser 쿠키가 함께 와야 한다")
	@SecurityRequirements
	@ApiResponse(responseCode = "200", description = "로그인 성공. refresh 토큰은 Set-Cookie로 발급하고 oauth_browser 쿠키는 지운다",
		headers = @Header(name = HttpHeaders.SET_COOKIE, description = "refresh_token=...; Path=/api/v1/auth; HttpOnly; SameSite=Lax"))
	@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR code 누락",
		content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "OAUTH_CODE_INVALID 모르는 code·만료(60초)·이미 사용·다른 브라우저·탈퇴 회원",
		content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@PostMapping("/exchange")
	public ResponseEntity<LoginResponse> exchange(
		@Valid @RequestBody OAuthExchangeRequest request,
		@Parameter(hidden = true) @CookieValue(name = OAuthBrowserCookieFactory.COOKIE_NAME, required = false) String browserKey
	) {
		// 쿠키가 없으면 null로 들어오고, 저장소가 OAUTH_CODE_INVALID로 처리한다
		LoginResult result = oAuthExchangeService.exchange(request.code(), browserKey);
		return ResponseEntity.ok()
			.header(HttpHeaders.SET_COOKIE, refreshTokenCookieFactory.create(result.refreshToken()).toString(),
				browserCookieFactory.delete().toString())
			.body(LoginResponse.from(result));
	}

	@Operation(summary = "Google 신규 가입", description = "Google 신규 회원 이동 주소(/join/terms)로 받은 signupToken + 닉네임·약관으로 가입 + 토큰 발급 (WEB-JOIN-02B). "
		+ "Google 로그인을 한 브라우저의 oauth_browser 쿠키가 함께 와야 한다. 가입에 실패하면 같은 signupToken으로 다시 시도할 수 있다")
	@SecurityRequirements
	@ApiResponse(responseCode = "201", description = "가입 완료. refresh 토큰은 Set-Cookie로 발급하고 oauth_browser 쿠키는 지운다",
		headers = @Header(name = HttpHeaders.SET_COOKIE, description = "refresh_token=...; Path=/api/v1/auth; HttpOnly; SameSite=Lax"))
	@ApiResponse(responseCode = "400", description = "VALIDATION_ERROR, REQUIRED_TERMS_NOT_AGREED",
		content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "SIGNUP_TOKEN_INVALID 위조·만료(10분)·이미 사용·다른 브라우저 → Google 로그인부터 다시",
		content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "409", description = "EMAIL_DUPLICATED, NICKNAME_DUPLICATED",
		content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@PostMapping("/signup")
	public ResponseEntity<SignupResponse> signup(
		@Valid @RequestBody OAuthSignupRequest request,
		@Parameter(hidden = true) @CookieValue(name = OAuthBrowserCookieFactory.COOKIE_NAME, required = false) String browserKey
	) {
		// 쿠키가 없으면 null로 들어오고, 저장소가 SIGNUP_TOKEN_INVALID로 처리한다
		SignupResult result = oAuthSignupService.signup(request, browserKey);
		return ResponseEntity.status(HttpStatus.CREATED)
			.header(HttpHeaders.SET_COOKIE, refreshTokenCookieFactory.create(result.refreshToken()).toString(),
				browserCookieFactory.delete().toString())
			.body(SignupResponse.from(result));
	}

}
