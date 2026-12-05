package com.pbit.api.domain.auth.service;

// Google이 알려준 로그인 사용자 정보. providerId는 Google 회원 고유 ID(sub)
public record GoogleProfile(String providerId, String email, boolean emailVerified) {
}
