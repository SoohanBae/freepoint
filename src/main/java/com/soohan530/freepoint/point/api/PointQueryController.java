package com.soohan530.freepoint.point.api;

import com.soohan530.freepoint.point.api.dto.ApiResponse;
import com.soohan530.freepoint.point.api.dto.BalanceResponse;
import com.soohan530.freepoint.point.application.usecase.PointQueryUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "포인트 조회", description = "잔액 조회 API")
@RestController
@RequestMapping("/api/v1")
public class PointQueryController {

	private final PointQueryUseCase pointQueryUseCase;

	public PointQueryController(PointQueryUseCase pointQueryUseCase) {
		this.pointQueryUseCase = pointQueryUseCase;
	}

	@Operation(
		summary = "잔액 조회",
		description = "회원의 사용 가능 잔액과 30일 이내 만료 예정액을 조회한다. 만료 lot이 있으면 지연 정산 후 반환한다."
	)
	@GetMapping("/users/{userId}/points/balance")
	public ResponseEntity<ApiResponse<BalanceResponse>> balance(@PathVariable long userId) {
		var result = pointQueryUseCase.getBalance(userId);
		var response = new BalanceResponse(
			result.userId(),
			result.availableBalance(),
			result.expiringAmountIn30Days(),
			result.nextExpireDate()
		);
		return ResponseEntity.ok(ApiResponse.of(response));
	}
}
