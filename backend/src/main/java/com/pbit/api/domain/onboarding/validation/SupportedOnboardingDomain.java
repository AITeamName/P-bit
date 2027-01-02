package com.pbit.api.domain.onboarding.validation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

// 온보딩 진단을 시작할 수 있는 도메인인지 확인한다.
// ETC는 고정 과제가 없고 처리 방식이 팀 미결정이라 받지 않는다 (interfaces.md 10장, system-design.md 7장 6번). 결정되면 이 검증을 바꾼다
@Documented
@Constraint(validatedBy = SupportedOnboardingDomainValidator.class)
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
public @interface SupportedOnboardingDomain {

	String message() default "아직 준비 중인 목적이에요. 다른 목적을 골라주세요";

	Class<?>[] groups() default {};

	Class<? extends Payload>[] payload() default {};

}
