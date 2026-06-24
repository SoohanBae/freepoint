package com.soohan530.freepoint.point.application.usecase;

import com.soohan530.freepoint.point.application.command.CancelEarnCommand;
import com.soohan530.freepoint.point.application.command.CancelUseCommand;
import com.soohan530.freepoint.point.application.command.CreateWalletCommand;
import com.soohan530.freepoint.point.application.command.EarnPointCommand;
import com.soohan530.freepoint.point.application.command.ManualEarnCommand;
import com.soohan530.freepoint.point.application.command.UsePointCommand;
import com.soohan530.freepoint.point.application.result.CancelEarnResult;
import com.soohan530.freepoint.point.application.result.CancelUseResult;
import com.soohan530.freepoint.point.application.result.CommandExecutionResult;
import com.soohan530.freepoint.point.application.result.CommandOutcome;
import com.soohan530.freepoint.point.application.result.CreateWalletResult;
import com.soohan530.freepoint.point.application.result.EarnPointResult;
import com.soohan530.freepoint.point.application.result.UsePointResult;
import com.soohan530.freepoint.point.application.service.CancelEarnService;
import com.soohan530.freepoint.point.application.service.CancelUseService;
import com.soohan530.freepoint.point.application.service.EarnPointService;
import com.soohan530.freepoint.point.application.service.ExpirationService;
import com.soohan530.freepoint.point.application.service.IdempotencyService;
import com.soohan530.freepoint.point.application.service.PointPolicyService;
import com.soohan530.freepoint.point.application.service.PointWalletTransaction;
import com.soohan530.freepoint.point.application.service.PointWalletService;
import com.soohan530.freepoint.point.application.service.UsePointService;
import com.soohan530.freepoint.point.domain.model.PointWallet;
import com.soohan530.freepoint.point.domain.type.TransactionType;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.function.Function;
import java.util.function.Supplier;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

@Service
public class PointCommandUseCase {

	private final PointWalletService pointWalletService;
	private final IdempotencyService idempotencyService;
	private final PointWalletTransaction pointWalletTransaction;
	private final ExpirationService expirationService;
	private final PointPolicyService pointPolicyService;
	private final EarnPointService earnPointService;
	private final CancelEarnService cancelEarnService;
	private final UsePointService usePointService;
	private final CancelUseService cancelUseService;
	private final Clock clock;

	public PointCommandUseCase(
		PointWalletService pointWalletService,
		IdempotencyService idempotencyService,
		PointWalletTransaction pointWalletTransaction,
		ExpirationService expirationService,
		PointPolicyService pointPolicyService,
		EarnPointService earnPointService,
		CancelEarnService cancelEarnService,
		UsePointService usePointService,
		CancelUseService cancelUseService,
		Clock clock
	) {
		this.pointWalletService = pointWalletService;
		this.idempotencyService = idempotencyService;
		this.pointWalletTransaction = pointWalletTransaction;
		this.expirationService = expirationService;
		this.pointPolicyService = pointPolicyService;
		this.earnPointService = earnPointService;
		this.cancelEarnService = cancelEarnService;
		this.usePointService = usePointService;
		this.cancelUseService = cancelUseService;
		this.clock = clock;
	}

	public CreateWalletResult createWallet(CreateWalletCommand command) {
		return pointWalletService.createWalletIfAbsent(command.userId());
	}

	public CommandOutcome<EarnPointResult> earn(EarnPointCommand command) {
		var time = currentCommandTime();
		var request = earnPointService.prepareEarn(command, time.transactionAt(), time.currentDate());
		return executeIdempotently(
			TransactionType.EARN,
			request.requestId(),
			operationId -> earnPointService.replayIfSameRequest(operationId, request),
			() -> executeForWallet(
				request.userId(),
				time,
				TransactionType.EARN,
				request.requestId(),
				wallet -> {
					pointPolicyService.validateEarn(wallet, request.amount(), time.transactionAt());
					return earnPointService.createEarn(wallet, request, time.transactionAt());
				}
			)
		);
	}

	public CommandOutcome<EarnPointResult> manualEarn(ManualEarnCommand command) {
		var time = currentCommandTime();
		var request = earnPointService.prepareManualEarn(command, time.transactionAt(), time.currentDate());
		return executeIdempotently(
			TransactionType.EARN,
			request.requestId(),
			operationId -> earnPointService.replayIfSameRequest(operationId, request),
			() -> executeForWallet(
				request.userId(),
				time,
				TransactionType.EARN,
				request.requestId(),
				wallet -> {
					pointPolicyService.validateEarn(wallet, request.amount(), time.transactionAt());
					return earnPointService.createEarn(wallet, request, time.transactionAt());
				}
			)
		);
	}

	public CommandOutcome<CancelEarnResult> cancelEarn(CancelEarnCommand command) {
		var time = currentCommandTime();
		cancelEarnService.validateCancelCommand(command);
		return executeIdempotently(
			TransactionType.EARN_CANCEL,
			command.requestId(),
			operationId -> cancelEarnService.replayIfSameRequest(operationId, command),
			() -> executeForWallet(
				command.userId(),
				time,
				TransactionType.EARN_CANCEL,
				command.requestId(),
				wallet -> cancelEarnService.createCancel(
					wallet,
					command,
					time.transactionAt(),
					time.currentDate()
				)
			)
		);
	}

	public CommandOutcome<UsePointResult> use(UsePointCommand command) {
		var time = currentCommandTime();
		usePointService.validateUseCommand(command);
		return executeIdempotently(
			TransactionType.USE,
			command.requestId(),
			operationId -> usePointService.replayIfSameRequest(operationId, command),
			() -> {
				usePointService.validateOrderNotUsed(command.orderId());
				return executeForWallet(
					command.userId(),
					time,
					TransactionType.USE,
					command.requestId(),
					wallet -> usePointService.createUse(
						wallet,
						command,
						time.transactionAt(),
						time.currentDate()
					)
				);
			},
			() -> usePointService.validateOrderNotUsed(command.orderId())
		);
	}

	public CommandOutcome<CancelUseResult> cancelUse(CancelUseCommand command) {
		var time = currentCommandTime();
		cancelUseService.validateCancelUseCommand(command);
		return executeIdempotently(
			TransactionType.USE_CANCEL,
			command.requestId(),
			operationId -> cancelUseService.replayIfSameRequest(operationId, command, time.currentDate()),
			() -> {
				var expiredRestoreExpireDate = pointPolicyService.resolveUseCancelExpiredRestoreExpireDate(
					time.currentDate(),
					time.transactionAt()
				);
				return executeForWallet(
					command.userId(),
					time,
					TransactionType.USE_CANCEL,
					command.requestId(),
					wallet -> cancelUseService.createCancel(
						wallet,
						command,
						time.transactionAt(),
						time.currentDate(),
						expiredRestoreExpireDate
					)
				);
			}
		);
	}

	private <T> T executeForWallet(
		long userId,
		CommandTime time,
		TransactionType transactionType,
		String requestId,
		Function<PointWallet, CommandExecutionResult<T>> command
	) {
		return pointWalletTransaction.executeByUserId(userId, wallet -> {
			expirationService.expireWalletIfDue(wallet, time.currentDate(), time.transactionAt());
			var execution = command.apply(wallet);
			idempotencyService.saveResult(transactionType, requestId, execution.operationId());
			return execution.result();
		});
	}

	private <T> CommandOutcome<T> executeIdempotently(
		TransactionType transactionType,
		String requestId,
		Function<Long, T> replay,
		Supplier<T> create
	) {
		return executeIdempotently(transactionType, requestId, replay, create, () -> {
		});
	}

	private <T> CommandOutcome<T> executeIdempotently(
		TransactionType transactionType,
		String requestId,
		Function<Long, T> replay,
		Supplier<T> create,
		Runnable unresolvedDuplicateHandler
	) {
		var existingOperationId = idempotencyService.findExistingOperationId(transactionType, requestId);
		if (existingOperationId.isPresent()) {
			return CommandOutcome.replayed(replay.apply(existingOperationId.get()));
		}
		try {
			return CommandOutcome.created(create.get());
		} catch (DataIntegrityViolationException exception) {
			var duplicateOperationId = idempotencyService.findExistingOperationId(transactionType, requestId);
			if (duplicateOperationId.isPresent()) {
				return CommandOutcome.replayed(replay.apply(duplicateOperationId.get()));
			}
			unresolvedDuplicateHandler.run();
			throw exception;
		}
	}

	private CommandTime currentCommandTime() {
		Instant instant = clock.instant();
		var transactionAt = LocalDateTime.ofInstant(instant, clock.getZone());
		return new CommandTime(transactionAt, transactionAt.toLocalDate());
	}

	private record CommandTime(LocalDateTime transactionAt, LocalDate currentDate) {
	}
}
