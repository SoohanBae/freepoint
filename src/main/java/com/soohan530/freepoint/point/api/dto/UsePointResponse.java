package com.soohan530.freepoint.point.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Schema(description = "주문 포인트 사용 응답")
public record UsePointResponse(
	@Schema(description = "생성된 사용 operation ID", example = "3")
	Long operationId,

	@Schema(description = "주문 ID", example = "A1234")
	String orderId,

	@Schema(description = "사용액", example = "1200")
	long usedAmount,

	@Schema(description = "현재 취소 가능한 사용액", example = "1200")
	long cancelableAmount,

	@Schema(description = "적립 lot별 차감 결과")
	List<AllocationResponse> allocations,

	@Schema(description = "사용 완료 후 회원 잔액", example = "300")
	long availableBalance,

	@Schema(description = "사용 처리 시각", example = "2026-06-10T15:00:00")
	LocalDateTime transactionAt
) {

	@Schema(description = "lot별 사용 배분")
	public record AllocationResponse(
		@Schema(description = "생성된 USE lot entry ID", example = "21")
		Long lotEntryId,

		@Schema(description = "USE operation ID", example = "3")
		Long operationId,

		@Schema(description = "배분 대상 EARN 거래 ID", example = "11")
		Long earnOperationId,

		@Schema(description = "해당 lot에서 차감된 금액", example = "1000")
		long usedAmount,

		@Schema(description = "lot 만료일", example = "2026-06-11")
		LocalDate expireDate,

		@Schema(description = "관리자 수기 지급 lot 여부", example = "false")
		boolean manual
	) {
	}
}
