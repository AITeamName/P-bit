package com.pbit.api.domain.auth.service;

import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.pbit.api.domain.user.entity.AuthProvider;
import com.pbit.api.domain.user.entity.User;
import com.pbit.api.domain.user.repository.UserRepository;
import com.pbit.api.domain.user.validation.UserRules;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class GoogleLoginService {

	private final UserRepository userRepository;

	// Google 인증을 통과한 사용자를 기존 회원·신규·이메일 중복·거절로 나눈다 (api.md 2.5)
	@Transactional(readOnly = true)
	public GoogleLoginResult resolve(GoogleProfile profile) {
		// 미인증 이메일을 받으면 남의 이메일로 먼저 가입해 둘 수 있다
		if (!StringUtils.hasText(profile.providerId()) || !StringUtils.hasText(profile.email()) || !profile.emailVerified()) {
			return GoogleLoginResult.rejected();
		}

		// Google 이메일은 바뀔 수 있어 고유 ID로 먼저 찾는다
		Optional<User> googleUser = userRepository.findByProviderAndProviderId(AuthProvider.GOOGLE, profile.providerId());
		if (googleUser.isPresent()) {
			User user = googleUser.get();
			return user.isDeleted() ? GoogleLoginResult.rejected() : GoogleLoginResult.existing(user.getId());
		}

		return userRepository.findByEmail(UserRules.normalizeEmail(profile.email()))
			.map(GoogleLoginService::resolveSameEmail)
			.orElseGet(GoogleLoginResult::newUser);
	}

	// 이메일 로그인을 안내할 수 있는 것은 탈퇴하지 않은 LOCAL 회원뿐이다
	private static GoogleLoginResult resolveSameEmail(User user) {
		boolean canLoginByEmail = !user.isDeleted() && user.getProvider() == AuthProvider.LOCAL;
		return canLoginByEmail ? GoogleLoginResult.emailExists() : GoogleLoginResult.rejected();
	}

}
