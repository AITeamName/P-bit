package com.pbit.api.domain.auth.handler;

import java.io.IOException;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

// Google 로그인이 끝난 브라우저를 웹 화면으로 보낸다 (api.md 2.5)
@Component
public class OAuthRedirector {

	private final String webOrigin;

	// 허용 출처가 여러 개면 첫 번째가 웹 주소다
	public OAuthRedirector(@Value("${app.cors.allowed-origins}") List<String> allowedOrigins) {
		this.webOrigin = allowedOrigins.get(0);
	}

	void toCallback(HttpServletRequest request, HttpServletResponse response, String code) throws IOException {
		redirect(request, response, "/auth/callback", "code", code);
	}

	// 신규 회원은 약관 동의 화면부터 거친다. 웹이 signupToken을 닉네임 화면(/join/nickname)으로 넘긴다 (WEB-JOIN-01 → 02B)
	void toSignup(HttpServletRequest request, HttpServletResponse response, String signupToken) throws IOException {
		redirect(request, response, "/join/terms", "signupToken", signupToken);
	}

	void toEmailExists(HttpServletRequest request, HttpServletResponse response) throws IOException {
		redirect(request, response, "/login", "error", "email_exists");
	}

	void toFailed(HttpServletRequest request, HttpServletResponse response) throws IOException {
		redirect(request, response, "/login", "error", "oauth_failed");
	}

	private void redirect(HttpServletRequest request, HttpServletResponse response, String path, String name, String value)
			throws IOException {
		// Google에 다녀오는 동안만 쓰는 세션이다. 로그인 상태는 JWT로만 관리한다
		HttpSession session = request.getSession(false);
		if (session != null) {
			session.invalidate();
		}
		response.sendRedirect(UriComponentsBuilder.fromUriString(webOrigin).path(path).queryParam(name, value).build().toUriString());
	}

}
