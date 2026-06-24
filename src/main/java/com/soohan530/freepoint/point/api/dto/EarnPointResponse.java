package com.soohan530.freepoint.point.api.dto;

import com.soohan530.freepoint.point.domain.type.EarnType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Schema(description = "적립(일반·수기) 응답")
public record EarnPointResponse(
	@Schema(description = "적립 operation ID", example = "1")
	Long operationId,

	@Schema(description = "생성된 적립 lot ID", example = "10")
	Long lotId,

	@Schema(description = "적립 회원 ID", example = "10001")
	long userId,

	@Schema(description = "적립액", example = "1000")
	long amount,

	@Schema(description = "적용된 적립 유형", example = "EVENT")
	EarnType earnType,

	@Schema(description = "적립 완료 후 회원 잔액", example = "1000")
	long availableBalance,

	@Schema(description = "실제 적용된 만료일", example = "2027-06-21")
	LocalDate expireDate,

	@Schema(description = "적립 처리 시각", example = "2026-06-21T21:00:00")
	LocalDateTime transactionAt
) {
}
