package com.soohan530.freepoint.point.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

@Schema(description = "주문 포인트 사용 취소 요청")
public record CancelUseRequest(
	@Schema(description = "USE_CANCEL 거래 범위 재시도 키", example = "use-cancel-order-A1234-001", maxLength = 64)
	@NotBlank
	@Size(max = 64)
	String requestId,

	@Schema(description = "원 사용의 회원 ID", example = "10001", minimum = "1")
	@Positive
	long userId,

	@Schema(description = "원 사용의 외부 주문 ID", example = "A1234", maxLength = 64)
	@NotBlank
	@Size(max = 64)
	String orderId,

	@Schema(description = "이번에 취소할 사용액", example = "1100", minimum = "1")
	@Positive
	long amount,

	@Schema(description = "취소 참고 문구(마이페이지 미노출)", example = "주문 부분 취소", maxLength = 500)
	@Size(max = 500)
	String internalMemo
) {
}
