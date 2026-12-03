package com.pbit.api.domain.auth.service;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pbit.api.domain.auth.entity.ClientType;
import com.pbit.api.domain.user.entity.User;
import com.pbit.api.domain.user.repository.UserRepository;
import com.pbit.api.global.auth.JwtTokenProvider;
import com.pbit.api.global.error.BusinessException;
import com.pbit.api.global.error.ErrorCode;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class OAuthExchangeService {

	private final OAuthCodeStore oAuthCodeStore;
	private final UserRepository userRepository;
	private final JwtTokenProvider jwtTokenProvider;
	private final RefreshTokenService refreshTokenService;

	// Google 로그인 code를 우리 토큰으로 바꾼다. code를 준 뒤 탈퇴한 회원도 OAUTH_CODE_INVALID
	@Transactional
	public LoginResult exchange(String code, String browserKey) {
		UUID userId = oAuthCodeStore.take(code, browserKey);
		User user = userRepository.findById(userId)
			.filter(found -> !found.isDeleted())
			.orElseThrow(() -> new BusinessException(ErrorCode.OAUTH_CODE_INVALID));

		String accessToken = jwtTokenProvider.issueAccessToken(user.getId(), user.getRole().name());
		IssuedRefreshToken refreshToken = refreshTokenService.issue(user.getId(), ClientType.WEB);
		return new LoginResult(user.getId(), accessToken, jwtTokenProvider.accessTokenExpiresInSeconds(),
			user.isOnboardingCompleted(), refreshToken.rawToken());
	}

}
