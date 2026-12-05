package com.pbit.api.domain.auth.handler;

import java.io.IOException;

import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import com.pbit.api.domain.auth.service.GoogleLoginResult;
import com.pbit.api.domain.auth.service.GoogleLoginService;
import com.pbit.api.domain.auth.service.GoogleProfile;
import com.pbit.api.domain.auth.service.OAuthCodeStore;
import com.pbit.api.domain.auth.service.SignupTokenStore;
import com.pbit.api.global.auth.OAuthBrowserCookieFactory;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

// Google 인증에 성공한 뒤 회원 상태에 따라 웹 화면으로 보낸다
@Component
@RequiredArgsConstructor
public class OAuthSuccessHandler implements AuthenticationSuccessHandler {

	private final GoogleLoginService googleLoginService;
	private final OAuthCodeStore oAuthCodeStore;
	private final SignupTokenStore signupTokenStore;
	private final OAuthBrowserCookieFactory browserCookieFactory;
	private final OAuthRedirector redirector;

	@Override
	public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
			Authentication authentication) throws IOException {
		GoogleProfile profile = toProfile((OidcUser) authentication.getPrincipal());
		GoogleLoginResult result = googleLoginService.resolve(profile);

		switch (result.type()) {
			case EXISTING -> redirector.toCallback(request, response,
				oAuthCodeStore.issue(result.userId(), bindBrowser(response)));
			case NEW -> redirector.toSignup(request, response,
				signupTokenStore.issue(profile, bindBrowser(response)));
			case EMAIL_EXISTS -> redirector.toEmailExists(request, response);
			case REJECTED -> redirector.toFailed(request, response);
		}
	}

	private String bindBrowser(HttpServletResponse response) {
		String browserKey = browserCookieFactory.generateKey();
		response.addHeader(HttpHeaders.SET_COOKIE,
			browserCookieFactory.create(browserKey, SignupTokenStore.TTL).toString());
		return browserKey;
	}

	private static GoogleProfile toProfile(OidcUser user) {
		return new GoogleProfile(user.getSubject(), user.getEmail(), Boolean.TRUE.equals(user.getEmailVerified()));
	}

}
