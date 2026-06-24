package com.soohan530.freepoint.point.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;

@Schema(description = "잔액 조회 응답")
public record BalanceResponse(
	@Schema(description = "회원 ID", example = "10001")
	long userId,

	@Schema(description = "사용 가능 잔액", example = "6400")
	long availableBalance,

	@Schema(description = "30일 이내 만료 예정 금액", example = "5000")
	long expireWithin30DaysAmount,

	@Schema(description = "가장 빠른 만료 예정일", example = "2026-06-30")
	LocalDate nextExpireDate
) {
}
