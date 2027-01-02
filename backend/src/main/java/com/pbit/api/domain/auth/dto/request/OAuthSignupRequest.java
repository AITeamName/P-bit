package com.pbit.api.domain.auth.dto.request;

import java.util.List;

import com.pbit.api.domain.auth.dto.request.SignupRequest.Agreement;
import com.pbit.api.domain.auth.validation.UniqueTermCodes;
import com.pbit.api.domain.user.validation.Nickname;
import com.pbit.api.domain.user.validation.UserRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

// 이메일은 받지 않는다. Google이 인증한 값을 signupToken으로 찾는다
public record OAuthSignupRequest(
	@Schema(description = "Google 신규 회원 이동 주소(/join/terms)의 signupToken (10분, 1회용. 약관 동의·닉네임 입력 시간 포함)")
	@NotBlank(message = "signupToken이 필요해요") String signupToken,

	@Schema(description = UserRules.NICKNAME_DESCRIPTION, example = "도현",
		minLength = UserRules.NICKNAME_MIN, maxLength = UserRules.NICKNAME_MAX)
	@NotNull(message = UserRules.NICKNAME_MESSAGE) @Nickname
	String nickname,

	@Schema(description = "약관 동의 목록. 빠진 약관은 미동의로 처리하고, 같은 termCode가 두 번 오면 거부한다")
	@NotNull @UniqueTermCodes
	List<@NotNull @Valid Agreement> agreements
) {
}
