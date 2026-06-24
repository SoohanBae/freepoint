package com.soohan530.freepoint.point.api;

import com.soohan530.freepoint.point.api.dto.ApiResponse;
import com.soohan530.freepoint.point.api.dto.EarnPointResponse;
import com.soohan530.freepoint.point.api.dto.ManualEarnRequest;
import com.soohan530.freepoint.point.application.command.ManualEarnCommand;
import com.soohan530.freepoint.point.application.usecase.PointCommandUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "관리자 포인트", description = "관리자 수기 지급 API")
@RestController
@RequestMapping("/api/v1/admin/users/{userId}/points")
public class AdminPointCommandController {

	private final PointCommandUseCase pointCommandUseCase;

	public AdminPointCommandController(PointCommandUseCase pointCommandUseCase) {
		this.pointCommandUseCase = pointCommandUseCase;
	}

	@Operation(
		summary = "관리자 수기 지급",
		description = "관리자가 회원에게 포인트를 수기 지급한다. earnType은 서버가 MANUAL로 고정한다."
	)
	@PostMapping("/manual-earns")
	public ResponseEntity<ApiResponse<EarnPointResponse>> manualEarn(
		@PathVariable long userId,
		@Valid @RequestBody ManualEarnRequest request
	) {
		var outcome = pointCommandUseCase.manualEarn(new ManualEarnCommand(
			request.requestId(),
			userId,
			request.amount(),
			request.expireDate(),
			request.internalMemo()
		));
		var result = outcome.result();
		var response = new EarnPointResponse(
			result.id(),
			result.lotId(),
			result.userId(),
			result.amount(),
			result.earnType(),
			result.availableBalance(),
			result.expireDate(),
			result.transactionAt()
		);
		var status = outcome.newlyCreated() ? HttpStatus.CREATED : HttpStatus.OK;
		return ResponseEntity.status(status).body(ApiResponse.of(response));
	}
}
