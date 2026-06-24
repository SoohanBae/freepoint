package com.soohan530.freepoint.point.api.dto;

import com.soohan530.freepoint.point.domain.type.EarnType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

@Schema(description = "일반 적립 요청")
public record EarnPointRequest(
	@Schema(description = "EARN 거래 범위 재시도 키", example = "earn-20260621-user-10001-001", maxLength = 64)
	@NotBlank
	@Size(max = 64)
	String requestId,

	@Schema(description = "적립할 회원 ID", example = "10001", minimum = "1")
	@Positive
	long userId,

	@Schema(description = "적립 포인트", example = "1000", minimum = "1")
	@Positive
	long amount,

	@Schema(description = "만료일. 생략 시 기본 365일 적용", example = "2027-06-21")
	LocalDate expireDate,

	@Schema(description = "일반 적립 유형", example = "EVENT")
	@NotNull
	EarnType earnType,

	@Schema(description = "운영 참고 문구(마이페이지 미노출)", example = "여름 프로모션 참여 리워드", maxLength = 500)
	@Size(max = 500)
	String internalMemo
) {
}
