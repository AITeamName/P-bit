package com.pbit.api.domain.onboarding.validation;

import com.pbit.api.domain.user.entity.Domain;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class SupportedOnboardingDomainValidator implements ConstraintValidator<SupportedOnboardingDomain, Domain> {

	@Override
	public boolean isValid(Domain domain, ConstraintValidatorContext context) {
		return domain != Domain.ETC; // null은 @NotNull이 처리한다
	}

}
