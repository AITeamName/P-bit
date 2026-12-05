package com.pbit.api.domain.auth.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public record OAuthExchangeRequest(
	@Schema(description = "/auth/callback 주소의 code (60초, 1회용)")
	@NotBlank(message = "code가 필요해요") String code
) {
}
