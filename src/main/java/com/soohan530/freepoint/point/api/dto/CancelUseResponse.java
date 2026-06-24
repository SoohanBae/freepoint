package com.soohan530.freepoint.point.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Schema(description = "주문 포인트 사용 취소 응답")
public record CancelUseResponse(
	@Schema(description = "생성된 사용 취소 operation ID", example = "4")
	Long cancelOperationId,

	@Schema(description = "원 사용 operation ID", example = "3")
	Long originalUseOperationId,

	@Schema(description = "이번 사용 취소액", example = "1100")
	long cancelAmount,

	@Schema(description = "실제 복원액", example = "1100")
	long restoredAmount,

	@Schema(description = "원 사용의 누적 취소액", example = "1100")
	long cumulativeCancelledAmount,

	@Schema(description = "원 사용에서 추가로 취소 가능한 금액", example = "100")
	long remainingCancelableAmount,

	@Schema(description = "취소 완료 후 회원 잔액", example = "1400")
	long availableBalance,

	@Schema(description = "취소 처리 시각", example = "2026-06-11T16:30:00")
	LocalDateTime transactionAt,

	@Schema(description = "원 배분별 복원 결과")
	List<RestorationResponse> restorations
) {

	@Schema(description = "사용 취소 복원 상세")
	public record RestorationResponse(
		@Schema(description = "원 적립 operation ID", example = "11")
		Long originalEarnOperationId,

		@Schema(description = "복원 유형", example = "NEW_EARN_EXPIRED_RESTORE")
		String restoreType,

		@Schema(description = "복원액", example = "1000")
		long restoredAmount,

		@Schema(description = "만료 사용분 즉시 EXPIRE operation ID. ORIGINAL_EARN이면 null", example = "5")
		Long expireOperationId,

		@Schema(description = "만료분 신규 EARN operation ID. ORIGINAL_EARN이면 null", example = "6")
		Long newEarnOperationId,

		@Schema(description = "신규 적립 만료일. ORIGINAL_EARN이면 null", example = "2026-06-18")
		LocalDate newExpireDate
	) {
	}
}
