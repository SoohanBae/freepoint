package com.soohan530.freepoint.point.application.service;

import com.soohan530.freepoint.point.application.command.CancelUseCommand;
import com.soohan530.freepoint.point.application.exception.PointApplicationException;
import com.soohan530.freepoint.point.application.exception.PointErrorCode;
import com.soohan530.freepoint.point.application.result.CancelUseResult;
import com.soohan530.freepoint.point.application.result.CommandExecutionResult;
import com.soohan530.freepoint.point.domain.model.PointLot;
import com.soohan530.freepoint.point.domain.model.PointLotEntry;
import com.soohan530.freepoint.point.domain.model.PointOperation;
import com.soohan530.freepoint.point.domain.model.PointUseCancelRestoration;
import com.soohan530.freepoint.point.domain.model.PointWallet;
import com.soohan530.freepoint.point.domain.type.EarnType;
import com.soohan530.freepoint.point.domain.type.RestoreType;
import com.soohan530.freepoint.point.domain.type.TransactionType;
import com.soohan530.freepoint.point.infrastructure.repository.PointLotEntryRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointLotRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointOperationRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointUseCancelRestorationRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointWalletRepository;
import com.soohan530.freepoint.point.infrastructure.repository.projection.UseCancelRestorationDetail;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public class CancelUseService {

	private static final Comparator<RestorableUseEntry> CANCEL_RESTORATION_ORDER = Comparator
		.comparing(RestorableUseEntry::expireDate)
		.thenComparing(entry -> entry.earnType() == EarnType.MANUAL ? 1 : 0)
		.thenComparing(RestorableUseEntry::sourceUseLotEntryId);

	private final PointOperationRepository pointOperationRepository;
	private final PointLotRepository pointLotRepository;
	private final PointLotEntryRepository pointLotEntryRepository;
	private final PointUseCancelRestorationRepository pointUseCancelRestorationRepository;
	private final PointWalletRepository pointWalletRepository;

	public CancelUseService(
		PointOperationRepository pointOperationRepository,
		PointLotRepository pointLotRepository,
		PointLotEntryRepository pointLotEntryRepository,
		PointUseCancelRestorationRepository pointUseCancelRestorationRepository,
		PointWalletRepository pointWalletRepository
	) {
		this.pointOperationRepository = pointOperationRepository;
		this.pointLotRepository = pointLotRepository;
		this.pointLotEntryRepository = pointLotEntryRepository;
		this.pointUseCancelRestorationRepository = pointUseCancelRestorationRepository;
		this.pointWalletRepository = pointWalletRepository;
	}

	public void validateCancelUseCommand(CancelUseCommand command) {
		if (command.requestId() == null || command.requestId().isBlank()) {
			throw PointApplicationException.missingRequestId();
		}
		if (command.orderId() == null || command.orderId().isBlank()) {
			throw operationNotFound();
		}
		if (command.amount() <= 0) {
			throw new PointApplicationException(PointErrorCode.INVALID_POINT_AMOUNT, "사용 취소 금액은 1 이상이어야 합니다.");
		}
	}

	public CommandExecutionResult<CancelUseResult> createCancel(
		PointWallet wallet,
		CancelUseCommand command,
		LocalDateTime transactionAt,
		LocalDate currentDate,
		LocalDate expiredRestoreExpireDate
	) {
		var sourceUseOperation = findOwnedUseOperationByOrderId(wallet, command.orderId());
		var sourceContext = lockCancelSourceContext(sourceUseOperation);
		var restorableEntries = toRestorableEntries(sourceContext, currentDate);
		var cancelableAmount = sumRestorableAmount(restorableEntries);
		validateCancelAmount(command.amount(), cancelableAmount);

		var plans = planRestoration(restorableEntries, command.amount());
		var operation = createUseCancelOperation(wallet, command, sourceUseOperation, transactionAt);
		var restorationResults = applyRestorationPlans(
			wallet,
			operation,
			sourceUseOperation,
			sourceContext,
			plans,
			transactionAt,
			expiredRestoreExpireDate
		);

		wallet.refreshNextExpireDate(pointLotRepository.findNextUsableExpireDate(wallet.getId(), currentDate).orElse(null));
		return buildCancelUseResult(
			operation,
			sourceUseOperation,
			command,
			cancelableAmount,
			wallet,
			restorationResults
		);
	}

	public CancelUseResult replayIfSameRequest(Long operationId, CancelUseCommand command, LocalDate currentDate) {
		var operation = pointOperationRepository.findById(operationId)
			.orElseThrow(this::requestIdAlreadyUsed);
		var wallet = pointWalletRepository.findById(operation.getWalletId())
			.orElseThrow(this::requestIdAlreadyUsed);
		var restorationDetails = pointUseCancelRestorationRepository.findRestorationDetailsByUseCancelOperationId(
			operationId
		);
		if (operation.getTransactionType() != TransactionType.USE_CANCEL
			|| wallet.getUserId() != command.userId()
			|| operation.getAmount() != command.amount()
			|| restorationDetails.isEmpty()) {
			throw requestIdAlreadyUsed();
		}

		var sourceUseOperation = findOwnedUseOperationByOrderId(wallet, command.orderId());
		if (referencesDifferentUseOperation(restorationDetails, sourceUseOperation.getId())) {
			throw requestIdAlreadyUsed();
		}

		var cancelAmounts = calculateCancelAmounts(sourceUseOperation, currentDate);
		return new CancelUseResult(
			operation.getId(),
			sourceUseOperation.getId(),
			command.amount(),
			command.amount(),
			cancelAmounts.cumulativeCancelledAmount(),
			cancelAmounts.remainingCancelableAmount(),
			wallet.getAvailableBalance(),
			operation.getTransactionAt(),
			toRestorationResults(restorationDetails)
		);
	}

	private PointOperation findOwnedUseOperationByOrderId(PointWallet wallet, String orderId) {
		var operation = pointOperationRepository.findByOrderId(orderId)
			.orElseThrow(this::operationNotFound);
		if (operation.getTransactionType() != TransactionType.USE || !operation.getWalletId().equals(wallet.getId())) {
			throw operationNotFound();
		}
		return operation;
	}

	private CancelSourceContext lockCancelSourceContext(PointOperation sourceUseOperation) {
		var sourceUseEntries = pointLotEntryRepository.findByPointOperationIdAndTransactionTypeOrderByIdAsc(
			sourceUseOperation.getId(),
			TransactionType.USE
		);
		var sourceLots = lockSourceLots(sourceUseEntries);
		var sourceEntryById = sourceUseEntries.stream()
			.collect(Collectors.toMap(PointLotEntry::getId, Function.identity()));
		var sourceLotById = sourceLots.stream()
			.collect(Collectors.toMap(PointLot::getId, Function.identity()));
		return new CancelSourceContext(sourceUseEntries, sourceEntryById, sourceLotById);
	}

	private List<PointLot> lockSourceLots(List<PointLotEntry> sourceUseEntries) {
		var lotIds = sourceUseEntries.stream()
			.map(PointLotEntry::getPointLotId)
			.distinct()
			.toList();
		if (lotIds.isEmpty()) {
			return List.of();
		}
		return pointLotRepository.findAllByIdInForUpdate(lotIds);
	}

	private List<RestorableUseEntry> toRestorableEntries(CancelSourceContext sourceContext, LocalDate currentDate) {
		var restoredAmountsByEntryId = pointUseCancelRestorationRepository.sumRestoredAmountsBySourceUseLotEntryIds(
			sourceContext.sourceUseEntries().stream()
				.map(PointLotEntry::getId)
				.toList()
		);
		return sourceContext.sourceUseEntries().stream()
			.map(entry -> restorableUseEntry(
				entry,
				sourceContext.sourceLotById().get(entry.getPointLotId()),
				currentDate,
				restoredAmountsByEntryId.getOrDefault(entry.getId(), 0L)
			))
			.filter(entry -> entry.restorableAmount() > 0)
			.sorted(CANCEL_RESTORATION_ORDER)
			.toList();
	}

	private RestorableUseEntry restorableUseEntry(
		PointLotEntry sourceUseEntry,
		PointLot sourceLot,
		LocalDate currentDate,
		long restoredAmount
	) {
		if (sourceLot == null) {
			throw operationNotFound();
		}
		var restorableAmount = Math.abs(sourceUseEntry.getAmount()) - restoredAmount;
		return new RestorableUseEntry(
			sourceUseEntry.getId(),
			restorableAmount,
			!currentDate.isBefore(sourceLot.getExpireDate()),
			sourceLot.getExpireDate(),
			sourceLot.getEarnType()
		);
	}

	private long sumRestorableAmount(List<RestorableUseEntry> restorableEntries) {
		return restorableEntries.stream()
			.mapToLong(RestorableUseEntry::restorableAmount)
			.sum();
	}

	private void validateCancelAmount(long requestedAmount, long cancelableAmount) {
		if (requestedAmount > cancelableAmount) {
			throw new PointApplicationException(PointErrorCode.POINT_CANCEL_AMOUNT_EXCEEDED, "취소 가능 금액을 초과했습니다.");
		}
	}

	private List<RestorationPlan> planRestoration(List<RestorableUseEntry> useEntries, long amount) {
		if (amount <= 0) {
			throw new IllegalArgumentException("amount must be positive.");
		}

		var remainingAmount = amount;
		var plans = new ArrayList<RestorationPlan>();
		for (var useEntry : useEntries) {
			if (remainingAmount == 0) {
				break;
			}
			if (useEntry.restorableAmount() <= 0) {
				continue;
			}

			var restoreAmount = Math.min(remainingAmount, useEntry.restorableAmount());
			plans.add(new RestorationPlan(
				useEntry.sourceUseLotEntryId(),
				restoreAmount,
				useEntry.expiredOriginalLot()
			));
			remainingAmount -= restoreAmount;
		}
		if (remainingAmount != 0) {
			throw new IllegalStateException("restorable use entries are not enough.");
		}
		return List.copyOf(plans);
	}

	private PointOperation createUseCancelOperation(
		PointWallet wallet,
		CancelUseCommand command,
		PointOperation sourceUseOperation,
		LocalDateTime transactionAt
	) {
		return pointOperationRepository.saveAndFlush(PointOperation.useCancel(
			wallet.getId(),
			command.amount(),
			wallet.getAvailableBalance() + command.amount(),
			"주문 " + sourceUseOperation.getOrderId() + " 포인트 사용 취소",
			null,
			command.internalMemo(),
			transactionAt
		));
	}

	private List<CancelUseResult.RestorationResult> applyRestorationPlans(
		PointWallet wallet,
		PointOperation operation,
		PointOperation sourceUseOperation,
		CancelSourceContext sourceContext,
		List<RestorationPlan> plans,
		LocalDateTime transactionAt,
		LocalDate expiredRestoreExpireDate
	) {
		var pendingRestorations = new ArrayList<PendingRestoration>();
		for (var plan : plans) {
			var sourceUseEntry = sourceContext.sourceEntryById().get(plan.sourceUseLotEntryId());
			var sourceLot = sourceContext.sourceLotById().get(sourceUseEntry.getPointLotId());
			var restoreEntry = restoreOriginalLot(wallet, operation, sourceLot, plan.amount(), transactionAt);
			pendingRestorations.add(new PendingRestoration(plan, sourceUseEntry, sourceLot, restoreEntry));
		}

		var restorationResults = new ArrayList<CancelUseResult.RestorationResult>();
		for (var pendingRestoration : pendingRestorations) {
			var result = pendingRestoration.plan().expiredOriginalLot()
				? completeExpiredOriginalLotRestoration(
					wallet,
					operation,
					sourceUseOperation,
					pendingRestoration,
					transactionAt,
					expiredRestoreExpireDate
				)
				: completeOriginalLotRestoration(operation, pendingRestoration, transactionAt);
			restorationResults.add(result);
		}
		return List.copyOf(restorationResults);
	}

	private CancelUseResult.RestorationResult completeOriginalLotRestoration(
		PointOperation operation,
		PendingRestoration pendingRestoration,
		LocalDateTime transactionAt
	) {
		pointUseCancelRestorationRepository.saveAndFlush(PointUseCancelRestoration.originalLot(
			operation.getId(),
			pendingRestoration.sourceUseEntry().getId(),
			pendingRestoration.restoreEntry().getId(),
			transactionAt
		));
		return new CancelUseResult.RestorationResult(
			pendingRestoration.sourceLot().getPointOperationId(),
			RestoreType.ORIGINAL_EARN.name(),
			pendingRestoration.plan().amount(),
			null,
			null,
			null
		);
	}

	private CancelUseResult.RestorationResult completeExpiredOriginalLotRestoration(
		PointWallet wallet,
		PointOperation operation,
		PointOperation sourceUseOperation,
		PendingRestoration pendingRestoration,
		LocalDateTime transactionAt,
		LocalDate expiredRestoreExpireDate
	) {
		var plan = pendingRestoration.plan();
		var sourceLot = pendingRestoration.sourceLot();
		var expireEntry = expireRestoredOriginalLot(wallet, sourceUseOperation, sourceLot, plan.amount(), transactionAt);
		var newLot = createExpiredRestoreEarn(
			wallet,
			sourceUseOperation,
			plan.amount(),
			transactionAt,
			expiredRestoreExpireDate
		);
		pointUseCancelRestorationRepository.saveAndFlush(PointUseCancelRestoration.expiredOriginalLot(
			operation.getId(),
			pendingRestoration.sourceUseEntry().getId(),
			pendingRestoration.restoreEntry().getId(),
			expireEntry.getId(),
			newLot.getId(),
			transactionAt
		));
		return new CancelUseResult.RestorationResult(
			sourceLot.getPointOperationId(),
			RestoreType.NEW_EARN_EXPIRED_RESTORE.name(),
			plan.amount(),
			expireEntry.getPointOperationId(),
			newLot.getPointOperationId(),
			newLot.getExpireDate()
		);
	}

	private PointLotEntry restoreOriginalLot(
		PointWallet wallet,
		PointOperation operation,
		PointLot sourceLot,
		long amount,
		LocalDateTime transactionAt
	) {
		sourceLot.restore(amount);
		var restoreEntry = pointLotEntryRepository.saveAndFlush(PointLotEntry.useCancel(
			sourceLot.getId(),
			operation.getId(),
			amount,
			sourceLot.getRemainingAmount(),
			transactionAt
		));
		wallet.increase(amount, sourceLot.getExpireDate());
		return restoreEntry;
	}

	private PointLotEntry expireRestoredOriginalLot(
		PointWallet wallet,
		PointOperation sourceUseOperation,
		PointLot sourceLot,
		long amount,
		LocalDateTime transactionAt
	) {
		var expireOperation = pointOperationRepository.saveAndFlush(PointOperation.expire(
			wallet.getId(),
			amount,
			wallet.getAvailableBalance() - amount,
			"만료 포인트 사용 취소분 만료",
			"주문 " + sourceUseOperation.getOrderId() + " 사용 취소",
			null,
			transactionAt
		));
		sourceLot.expireRemaining();
		var expireEntry = pointLotEntryRepository.saveAndFlush(PointLotEntry.expire(
			sourceLot.getId(),
			expireOperation.getId(),
			amount,
			sourceLot.getRemainingAmount(),
			transactionAt
		));
		wallet.decrease(amount);
		return expireEntry;
	}

	private PointLot createExpiredRestoreEarn(
		PointWallet wallet,
		PointOperation sourceUseOperation,
		long amount,
		LocalDateTime transactionAt,
		LocalDate expireDate
	) {
		var earnOperation = pointOperationRepository.saveAndFlush(PointOperation.earn(
			wallet.getId(),
			amount,
			wallet.getAvailableBalance() + amount,
			"주문 " + sourceUseOperation.getOrderId() + " 사용 취소 보상",
			null,
			null,
			transactionAt
		));
		var newLot = pointLotRepository.saveAndFlush(PointLot.create(
			earnOperation.getId(),
			wallet.getId(),
			amount,
			EarnType.USE_CANCEL_EXPIRED_RESTORE,
			expireDate,
			transactionAt
		));
		pointLotEntryRepository.saveAndFlush(PointLotEntry.earn(
			newLot.getId(),
			earnOperation.getId(),
			amount,
			amount,
			transactionAt
		));
		wallet.increase(amount, expireDate);
		return newLot;
	}

	private CommandExecutionResult<CancelUseResult> buildCancelUseResult(
		PointOperation operation,
		PointOperation sourceUseOperation,
		CancelUseCommand command,
		long cancelableAmount,
		PointWallet wallet,
		List<CancelUseResult.RestorationResult> restorationResults
	) {
		var originalUseAmount = Math.abs(sourceUseOperation.getAmount());
		var remainingCancelableAmount = cancelableAmount - command.amount();
		var cumulativeCancelledAmount = originalUseAmount - remainingCancelableAmount;
		return new CommandExecutionResult<>(
			new CancelUseResult(
				operation.getId(),
				sourceUseOperation.getId(),
				command.amount(),
				command.amount(),
				cumulativeCancelledAmount,
				remainingCancelableAmount,
				wallet.getAvailableBalance(),
				operation.getTransactionAt(),
				restorationResults
			),
			operation.getId()
		);
	}

	private boolean referencesDifferentUseOperation(List<UseCancelRestorationDetail> restorationDetails,
		Long useOperationId) {
		if (useOperationId == null) {
			return true;
		}
		var referencedUseOperationIds = restorationDetails.stream()
			.map(UseCancelRestorationDetail::getSourceUseOperationId)
			.collect(Collectors.toSet());
		return referencedUseOperationIds.size() != 1 || !referencedUseOperationIds.contains(useOperationId);
	}

	private CancelAmounts calculateCancelAmounts(PointOperation sourceUseOperation, LocalDate currentDate) {
		var sourceUseEntries = pointLotEntryRepository.findByPointOperationIdAndTransactionTypeOrderByIdAsc(
			sourceUseOperation.getId(),
			TransactionType.USE
		);
		var sourceLots = pointLotRepository.findAllById(
			sourceUseEntries.stream().map(PointLotEntry::getPointLotId).distinct().toList()
		);
		var sourceLotById = sourceLots.stream()
			.collect(Collectors.toMap(PointLot::getId, Function.identity()));
		var restoredAmountsByEntryId = pointUseCancelRestorationRepository.sumRestoredAmountsBySourceUseLotEntryIds(
			sourceUseEntries.stream()
				.map(PointLotEntry::getId)
				.toList()
		);
		var remainingCancelableAmount = sourceUseEntries.stream()
			.mapToLong(entry -> restorableUseEntry(
				entry,
				sourceLotById.get(entry.getPointLotId()),
				currentDate,
				restoredAmountsByEntryId.getOrDefault(entry.getId(), 0L)
			).restorableAmount())
			.sum();
		var originalUseAmount = Math.abs(sourceUseOperation.getAmount());
		return new CancelAmounts(
			originalUseAmount - remainingCancelableAmount,
			remainingCancelableAmount
		);
	}

	private List<CancelUseResult.RestorationResult> toRestorationResults(
		List<UseCancelRestorationDetail> restorationDetails
	) {
		return restorationDetails.stream()
			.map(this::toRestorationResult)
			.toList();
	}

	private CancelUseResult.RestorationResult toRestorationResult(UseCancelRestorationDetail restorationDetail) {
		return new CancelUseResult.RestorationResult(
			restorationDetail.getSourceEarnOperationId(),
			restorationDetail.getRestoreType(),
			restorationDetail.getRestoredAmount(),
			restorationDetail.getExpireOperationId(),
			restorationDetail.getNewEarnOperationId(),
			restorationDetail.getNewExpireDate()
		);
	}

	private record CancelSourceContext(
		List<PointLotEntry> sourceUseEntries,
		Map<Long, PointLotEntry> sourceEntryById,
		Map<Long, PointLot> sourceLotById
	) {
	}

	private record RestorableUseEntry(
		Long sourceUseLotEntryId,
		long restorableAmount,
		boolean expiredOriginalLot,
		LocalDate expireDate,
		EarnType earnType
	) {
	}

	private record RestorationPlan(Long sourceUseLotEntryId, long amount, boolean expiredOriginalLot) {
	}

	private record PendingRestoration(
		RestorationPlan plan,
		PointLotEntry sourceUseEntry,
		PointLot sourceLot,
		PointLotEntry restoreEntry
	) {
	}

	private record CancelAmounts(long cumulativeCancelledAmount, long remainingCancelableAmount) {
	}

	private PointApplicationException operationNotFound() {
		return new PointApplicationException(PointErrorCode.POINT_OPERATION_NOT_FOUND, "대상 사용 거래를 찾을 수 없습니다.");
	}

	private PointApplicationException requestIdAlreadyUsed() {
		return new PointApplicationException(PointErrorCode.REQUEST_ID_ALREADY_USED, "이미 사용된 requestId입니다.");
	}
}
