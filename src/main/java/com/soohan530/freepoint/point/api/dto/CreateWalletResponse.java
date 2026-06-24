package com.soohan530.freepoint.point.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;

@Schema(description = "회원 지갑 생성 응답")
public record CreateWalletResponse(
	@Schema(description = "point_wallet.id (거래 id와 구분)", example = "101")
	Long walletId,

	@Schema(description = "회원 ID", example = "10001")
	long userId,

	@Schema(description = "사용 가능 잔액. 신규 생성 시 0", example = "0")
	long availableBalance,

	@Schema(description = "가장 빠른 만료일. 신규 생성 시 null")
	LocalDate nextExpireDate,

	@Schema(description = "이번 호출로 신규 지갑을 INSERT했으면 true", example = "true")
	boolean created
) {
}
