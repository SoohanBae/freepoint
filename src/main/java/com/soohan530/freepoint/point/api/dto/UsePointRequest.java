package com.soohan530.freepoint.point.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

@Schema(description = "주문 포인트 사용 요청")
public record UsePointRequest(
	@Schema(description = "USE 거래 범위 재시도 키", example = "use-order-A1234-001", maxLength = 64)
	@NotBlank
	@Size(max = 64)
	String requestId,

	@Schema(description = "포인트를 사용할 회원 ID", example = "10001", minimum = "1")
	@Positive
	long userId,

	@Schema(description = "외부 주문 ID", example = "A1234", maxLength = 64)
	@NotBlank
	@Size(max = 64)
	String orderId,

	@Schema(description = "사용할 포인트", example = "1200", minimum = "1")
	@Positive
	long amount,

	@Schema(description = "운영 참고 문구(마이페이지 미노출)", maxLength = 500)
	@Size(max = 500)
	String internalMemo
) {
}
