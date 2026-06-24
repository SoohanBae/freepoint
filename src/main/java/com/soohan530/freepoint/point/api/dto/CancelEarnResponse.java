package com.soohan530.freepoint.point.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

@Schema(description = "적립 취소 응답")
public record CancelEarnResponse(
	@Schema(description = "생성된 적립 취소 operation ID", example = "2")
	Long cancelOperationId,

	@Schema(description = "원 적립 operation ID", example = "1")
	Long originalEarnOperationId,

	@Schema(description = "이번 취소액", example = "300")
	long cancelAmount,

	@Schema(description = "원 적립의 누적 취소액", example = "300")
	long cumulativeCancelledAmount,

	@Schema(description = "원 적립에서 추가로 취소 가능한 금액", example = "700")
	long remainingCancelableAmount,

	@Schema(description = "취소 완료 후 회원 잔액", example = "700")
	long availableBalance,

	@Schema(description = "취소 처리 시각", example = "2026-06-21T21:11:00")
	LocalDateTime transactionAt
) {
}
