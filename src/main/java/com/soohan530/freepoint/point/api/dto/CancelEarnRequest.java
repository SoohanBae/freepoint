package com.soohan530.freepoint.point.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

@Schema(description = "적립 취소 요청")
public record CancelEarnRequest(
	@Schema(description = "EARN_CANCEL 거래 범위 재시도 키", example = "earn-cancel-20260621-001", maxLength = 64)
	@NotBlank
	@Size(max = 64)
	String requestId,

	@Schema(description = "원 적립의 회원 ID", example = "10001", minimum = "1")
	@Positive
	long userId,

	@Schema(description = "원 적립 operation ID", example = "1", minimum = "1")
	@Positive
	long earnOperationId,

	@Schema(description = "이번에 취소할 금액", example = "300", minimum = "1")
	@Positive
	long amount,

	@Schema(description = "취소 참고 문구(마이페이지 미노출)", example = "프로모션 지급 조건 미충족", maxLength = 500)
	@Size(max = 500)
	String internalMemo
) {
}
