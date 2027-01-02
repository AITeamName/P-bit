package com.pbit.api.domain.onboarding.dto.request;

import com.pbit.api.domain.onboarding.validation.SupportedOnboardingDomain;
import com.pbit.api.domain.user.entity.Domain;
import com.pbit.api.domain.user.entity.SelfReportedLevel;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record OnboardingStartRequest(
	@Schema(description = "AI 사용 목적 (WEB-ONB-00). ETC는 아직 받지 않는다 (처리 방식 팀 미결정)", example = "MARKETING")
	@NotNull(message = "AI 사용 목적을 골라주세요") @SupportedOnboardingDomain
	Domain domain,

	@Schema(description = "자기신고 레벨 (WEB-ONB-001)", example = "INTERMEDIATE")
	@NotNull(message = "실력 수준을 골라주세요")
	SelfReportedLevel selfReportedLevel
) {
}
