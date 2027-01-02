package com.pbit.api.domain.user.validation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

// 닉네임 형식 검증. 정규화한 값으로 길이와 금지 문자를 확인한다 (규칙은 UserRules.isValidNickname).
// @Size는 정규화 전의 값을 UTF-16 길이로 세기 때문에 쓰지 않는다
@Documented
@Constraint(validatedBy = NicknameValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface Nickname {

	String message() default UserRules.NICKNAME_MESSAGE;

	Class<?>[] groups() default {};

	Class<? extends Payload>[] payload() default {};

}
