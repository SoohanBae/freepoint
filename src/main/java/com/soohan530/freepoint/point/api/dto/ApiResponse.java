package com.soohan530.freepoint.point.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

@Schema(description = "API 공통 성공 응답 래퍼")
public record ApiResponse<T>(
	@Schema(description = "업무 결과")
	T data,

	@Schema(description = "응답 시각", example = "2026-06-21T21:00:00")
	LocalDateTime requestedAt
) {

	public static <T> ApiResponse<T> of(T data) {
		return new ApiResponse<>(data, LocalDateTime.now());
	}
}
