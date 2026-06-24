package com.soohan530.freepoint.point.api;

import com.soohan530.freepoint.point.api.dto.ApiResponse;
import com.soohan530.freepoint.point.api.dto.CancelEarnRequest;
import com.soohan530.freepoint.point.api.dto.CancelEarnResponse;
import com.soohan530.freepoint.point.api.dto.CancelUseRequest;
import com.soohan530.freepoint.point.api.dto.CancelUseResponse;
import com.soohan530.freepoint.point.api.dto.CreateWalletResponse;
import com.soohan530.freepoint.point.api.dto.EarnPointRequest;
import com.soohan530.freepoint.point.api.dto.EarnPointResponse;
import com.soohan530.freepoint.point.api.dto.UsePointRequest;
import com.soohan530.freepoint.point.api.dto.UsePointResponse;
import com.soohan530.freepoint.point.application.command.CancelEarnCommand;
import com.soohan530.freepoint.point.application.command.CancelUseCommand;
import com.soohan530.freepoint.point.application.command.CreateWalletCommand;
import com.soohan530.freepoint.point.application.command.EarnPointCommand;
import com.soohan530.freepoint.point.application.command.UsePointCommand;
import com.soohan530.freepoint.point.application.result.CancelUseResult;
import com.soohan530.freepoint.point.application.result.CommandOutcome;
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

@Tag(name = "포인트 명령", description = "적립, 사용, 취소 등 포인트 변경 API")
@RestController
@RequestMapping("/api/v1")
public class PointCommandController {

	private final PointCommandUseCase pointCommandUseCase;

	public PointCommandController(PointCommandUseCase pointCommandUseCase) {
		this.pointCommandUseCase = pointCommandUseCase;
	}

	@Operation(
		summary = "회원 지갑 생성",
		description = "회원 가입 시 회원당 지갑을 하나만 생성한다. 신규 생성은 201, 동일 userId 재호출은 200을 반환한다."
	)
	@PostMapping("/users/{userId}/points/wallet")
	public ResponseEntity<ApiResponse<CreateWalletResponse>> createWallet(@PathVariable long userId) {
		var result = pointCommandUseCase.createWallet(new CreateWalletCommand(userId));
		var response = new CreateWalletResponse(
			result.walletId(),
			result.userId(),
			result.availableBalance(),
			result.nextExpireDate(),
			result.created()
		);
		var status = result.created() ? HttpStatus.CREATED : HttpStatus.OK;
		return ResponseEntity.status(status).body(ApiResponse.of(response));
	}

	@Operation(
		summary = "일반 적립",
		description = "일반 적립 유형(PURCHASE_REWARD, REVIEW_REWARD, EVENT)으로 포인트를 적립한다. 신규 거래는 201, 멱등 재요청은 200을 반환한다."
	)
	@PostMapping("/points/earn")
	public ResponseEntity<ApiResponse<EarnPointResponse>> earn(@Valid @RequestBody EarnPointRequest request) {
		var outcome = pointCommandUseCase.earn(new EarnPointCommand(
			request.requestId(),
			request.userId(),
			request.amount(),
			request.expireDate(),
			request.earnType(),
			request.internalMemo()
		));
		return commandResponse(toEarnPointResponse(outcome.result()), outcome.newlyCreated());
	}

	@Operation(
		summary = "적립 취소",
		description = "원 적립 operation을 취소한다. 일부라도 사용된 적립은 취소할 수 없다."
	)
	@PostMapping("/points/earn/cancel")
	public ResponseEntity<ApiResponse<CancelEarnResponse>> cancelEarn(
		@Valid @RequestBody CancelEarnRequest request
	) {
		var outcome = pointCommandUseCase.cancelEarn(new CancelEarnCommand(
			request.requestId(),
			request.userId(),
			request.earnOperationId(),
			request.amount(),
			request.internalMemo()
		));
		var result = outcome.result();
		var response = new CancelEarnResponse(
			result.cancelOperationId(),
			result.originalEarnOperationId(),
			result.cancelAmount(),
			result.cumulativeCancelledAmount(),
			result.remainingCancelableAmount(),
			result.availableBalance(),
			result.transactionAt()
		);
		return commandResponse(response, outcome.newlyCreated());
	}

	@Operation(
		summary = "주문 포인트 사용",
		description = "주문 결제에 포인트를 사용한다. 만료일이 빠른 lot부터 차감하며, MANUAL lot이 우선한다."
	)
	@PostMapping("/points/use")
	public ResponseEntity<ApiResponse<UsePointResponse>> use(@Valid @RequestBody UsePointRequest request) {
		var outcome = pointCommandUseCase.use(new UsePointCommand(
			request.requestId(),
			request.userId(),
			request.orderId(),
			request.amount(),
			request.internalMemo()
		));
		var result = outcome.result();
		var response = new UsePointResponse(
			result.id(),
			result.orderId(),
			result.usedAmount(),
			result.cancelableAmount(),
			result.allocations().stream()
				.map(a -> new UsePointResponse.AllocationResponse(
					a.lotEntryId(),
					a.operationId(),
					a.earnOperationId(),
					a.usedAmount(),
					a.expireDate(),
					a.manual()))
				.toList(),
			result.availableBalance(),
			result.transactionAt()
		);
		return commandResponse(response, outcome.newlyCreated());
	}

	@Operation(
		summary = "사용 취소",
		description = "원 사용 operation을 취소하고 lot별로 복원한다. 만료된 원 적립분은 신규 EARN으로 복원될 수 있다."
	)
	@PostMapping("/points/use/cancel")
	public ResponseEntity<ApiResponse<CancelUseResponse>> cancelUse(
		@Valid @RequestBody CancelUseRequest request
	) {
		var outcome = pointCommandUseCase.cancelUse(new CancelUseCommand(
			request.requestId(),
			request.userId(),
			request.orderId(),
			request.amount(),
			request.internalMemo()
		));
		return commandResponse(toCancelUseResponse(outcome.result()), outcome.newlyCreated());
	}

	private EarnPointResponse toEarnPointResponse(com.soohan530.freepoint.point.application.result.EarnPointResult result) {
		return new EarnPointResponse(
			result.id(),
			result.lotId(),
			result.userId(),
			result.amount(),
			result.earnType(),
			result.availableBalance(),
			result.expireDate(),
			result.transactionAt()
		);
	}

	private CancelUseResponse toCancelUseResponse(CancelUseResult result) {
		return new CancelUseResponse(
			result.cancelOperationId(),
			result.originalUseOperationId(),
			result.cancelAmount(),
			result.restoredAmount(),
			result.cumulativeCancelledAmount(),
			result.remainingCancelableAmount(),
			result.availableBalance(),
			result.transactionAt(),
			result.restorations().stream()
				.map(r -> new CancelUseResponse.RestorationResponse(
					r.originalEarnOperationId(),
					r.restoreType(),
					r.restoredAmount(),
					r.expireOperationId(),
					r.newEarnOperationId(),
					r.newExpireDate()
				))
				.toList()
		);
	}

	private <T> ResponseEntity<ApiResponse<T>> commandResponse(T response, boolean newlyCreated) {
		var status = newlyCreated ? HttpStatus.CREATED : HttpStatus.OK;
		return ResponseEntity.status(status).body(ApiResponse.of(response));
	}
}
