package com.pbit.api.domain.auth.service;

import java.util.UUID;

// Google 인증 뒤 어디로 보낼지에 대한 판단. userId는 EXISTING일 때만 있다
public record GoogleLoginResult(Type type, UUID userId) {

	public enum Type {
		// 기존 Google 회원
		EXISTING,
		// 신규 가입 대상
		NEW,
		// 같은 이메일의 이메일 가입(LOCAL) 회원이 있음
		EMAIL_EXISTS,
		// 로그인도 가입도 할 수 없음
		REJECTED
	}

	static GoogleLoginResult existing(UUID userId) {
		return new GoogleLoginResult(Type.EXISTING, userId);
	}

	static GoogleLoginResult newUser() {
		return new GoogleLoginResult(Type.NEW, null);
	}

	static GoogleLoginResult emailExists() {
		return new GoogleLoginResult(Type.EMAIL_EXISTS, null);
	}

	static GoogleLoginResult rejected() {
		return new GoogleLoginResult(Type.REJECTED, null);
	}

}
