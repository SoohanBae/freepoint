package com.soohan530.freepoint.point.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

@Schema(description = "관리자 수기 지급 요청")
public record ManualEarnRequest(
	@Schema(description = "EARN 거래 범위 재시도 키", example = "manual-earn-user-10001-20260621-001", maxLength = 64)
	@NotBlank
	@Size(max = 64)
	String requestId,

	@Schema(description = "수기 지급액", example = "5000", minimum = "1")
	@Positive
	long amount,

	@Schema(description = "만료일. 생략 시 기본 365일 적용", example = "2026-06-30")
	LocalDate expireDate,

	@Schema(description = "지급 근거 참고 문구(마이페이지 미노출)", example = "고객 보상 지급 CS-20260621-77", maxLength = 500)
	@Size(max = 500)
	String internalMemo
) {
}
