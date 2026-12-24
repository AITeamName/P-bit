package com.pbit.api.domain.user.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class NicknameValidator implements ConstraintValidator<Nickname, String> {

	@Override
	public boolean isValid(String nickname, ConstraintValidatorContext context) {
		// null은 @NotNull이 처리한다
		return nickname == null || UserRules.isValidNickname(nickname);
	}

}
