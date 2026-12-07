package com.pbit.api.domain.auth.service;

import org.springframework.stereotype.Service;

import com.pbit.api.domain.auth.dto.request.OAuthSignupRequest;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class OAuthSignupService {

	private final SignupTokenStore signupTokenStore;
	private final SignupService signupService;

	// 트랜잭션은 SignupService에 있다. 가입이 커밋된 뒤에만 토큰을 지워야
	// 닉네임 중복 등으로 실패했을 때 같은 토큰으로 다시 시도할 수 있다
	public SignupResult signup(OAuthSignupRequest request, String browserKey) {
		GoogleProfile profile = signupTokenStore.get(request.signupToken(), browserKey);
		SignupResult result = signupService.signupGoogle(profile, request.nickname(), request.agreements());
		signupTokenStore.remove(request.signupToken());
		return result;
	}

}
