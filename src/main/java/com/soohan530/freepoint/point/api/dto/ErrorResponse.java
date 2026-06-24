package com.soohan530.freepoint.point.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Schema(description = "API 공통 실패 응답")
public record ErrorResponse(
	@Schema(description = "오류 본문")
	ErrorBody error,

	@Schema(description = "응답 시각", example = "2026-06-21T21:00:00")
	LocalDateTime requestedAt
) {

	public static ErrorResponse of(String code, String message) {
		return new ErrorResponse(new ErrorBody(code, message, null), LocalDateTime.now());
	}

	public static ErrorResponse withFields(String code, String message, List<FieldError> fields) {
		return new ErrorResponse(
			new ErrorBody(code, message, Map.of("fields", fields)),
			LocalDateTime.now()
		);
	}

	public static ErrorResponse withDetails(String code, String message, Map<String, Object> details) {
		return new ErrorResponse(new ErrorBody(code, message, details), LocalDateTime.now());
	}

	@Schema(description = "오류 코드·메시지·상세")
	public record ErrorBody(
		@Schema(description = "오류 코드", example = "POINT_BALANCE_NOT_ENOUGH")
		String code,

		@Schema(description = "오류 메시지", example = "사용 가능한 포인트가 부족합니다.")
		String message,

		@Schema(description = "추가 상세 정보")
		Map<String, Object> details
	) {
	}

	@Schema(description = "필드 검증 오류")
	public record FieldError(
		@Schema(description = "필드명", example = "amount")
		String field,

		@Schema(description = "오류 사유", example = "1 이상의 정수여야 합니다.")
		String reason
	) {
	}
}
