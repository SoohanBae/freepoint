package com.soohan530.freepoint.point.application.service;

import com.soohan530.freepoint.point.application.command.UsePointCommand;
import com.soohan530.freepoint.point.application.exception.PointApplicationException;
import com.soohan530.freepoint.point.application.exception.PointErrorCode;
import com.soohan530.freepoint.point.application.result.CommandExecutionResult;
import com.soohan530.freepoint.point.application.result.UsePointResult;
import com.soohan530.freepoint.point.domain.model.PointLot;
import com.soohan530.freepoint.point.domain.model.PointLotEntry;
import com.soohan530.freepoint.point.domain.model.PointOperation;
import com.soohan530.freepoint.point.domain.model.PointWallet;
import com.soohan530.freepoint.point.domain.type.EarnType;
import com.soohan530.freepoint.point.domain.type.TransactionType;
import com.soohan530.freepoint.point.infrastructure.repository.PointLotEntryRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointLotRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointOperationRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointUseCancelRestorationRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointWalletRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public class UsePointService {

	private final PointOperationRepository pointOperationRepository;
	private final PointLotRepository pointLotRepository;
	private final PointLotEntryRepository pointLotEntryRepository;
	private final PointWalletRepository pointWalletRepository;
	private final PointUseCancelRestorationRepository pointUseCancelRestorationRepository;

	public UsePointService(
		PointOperationRepository pointOperationRepository,
		PointLotRepository pointLotRepository,
		PointLotEntryRepository pointLotEntryRepository,
		PointWalletRepository pointWalletRepository,
		PointUseCancelRestorationRepository pointUseCancelRestorationRepository
	) {
		this.pointOperationRepository = pointOperationRepository;
		this.pointLotRepository = pointLotRepository;
		this.pointLotEntryRepository = pointLotEntryRepository;
		this.pointWalletRepository = pointWalletRepository;
		this.pointUseCancelRestorationRepository = pointUseCancelRestorationRepository;
	}

	public void validateUseCommand(UsePointCommand command) {
		validateCommandFields(command);
	}

	public void validateOrderNotUsed(String orderId) {
		pointOperationRepository.findByOrderId(orderId)
			.ifPresent(operation -> {
				throw orderAlreadyUsed();
			});
	}

	public CommandExecutionResult<UsePointResult> createUse(
		PointWallet wallet,
		UsePointCommand command,
		LocalDateTime transactionAt,
		LocalDate currentDate
	) {
		validateSufficientBalance(wallet, command);

		var lockedUse = lockUsableLotsForUse(wallet, command, currentDate);
		var balanceAfter = wallet.getAvailableBalance() - command.amount();
		var operation = pointOperationRepository.saveAndFlush(PointOperation.use(
			wallet.getId(),
			command.amount(),
			balanceAfter,
			"주문 " + command.orderId() + " 포인트 사용",
			null,
			command.internalMemo(),
			command.orderId(),
			transactionAt
		));
		var allocationResults = applyUseAllocations(
			lockedUse.lockedLotsById(),
			lockedUse.allocations(),
			operation,
			transactionAt
		);

		wallet.decrease(command.amount());
		wallet.refreshNextExpireDate(pointLotRepository.findNextUsableExpireDate(wallet.getId(), currentDate).orElse(null));

		return new CommandExecutionResult<>(
			new UsePointResult(
				operation.getId(),
				command.orderId(),
				command.amount(),
				command.amount(),
				allocationResults,
				wallet.getAvailableBalance(),
				operation.getTransactionAt()
			),
			operation.getId()
		);
	}

	private void validateSufficientBalance(PointWallet wallet, UsePointCommand command) {
		if (wallet.getAvailableBalance() < command.amount()) {
			throw new PointApplicationException(
				PointErrorCode.POINT_BALANCE_NOT_ENOUGH,
				"사용 가능한 포인트가 부족합니다.",
				Map.of(
					"requestedAmount", command.amount(),
					"availableBalance", wallet.getAvailableBalance()
				)
			);
		}
	}

	private LockedUseAllocations lockUsableLotsForUse(
		PointWallet wallet,
		UsePointCommand command,
		LocalDate currentDate
	) {
		var candidateLots = pointLotRepository.findUsableLots(wallet.getId(), currentDate);
		var plannedAllocations = allocate(command, currentDate, candidateLots, wallet.getAvailableBalance());
		var lotIds = plannedAllocations.stream().map(LotAllocation::pointLotId).toList();
		var lockedLotsById = pointLotRepository.findAllByIdInForUpdate(lotIds).stream()
			.collect(Collectors.toMap(PointLot::getId, Function.identity()));
		var lockedLotsInOrder = candidateLots.stream()
			.filter(lot -> lockedLotsById.containsKey(lot.getId()))
			.map(lot -> lockedLotsById.get(lot.getId()))
			.toList();
		var allocations = allocate(command, currentDate, lockedLotsInOrder, wallet.getAvailableBalance());
		return new LockedUseAllocations(lockedLotsById, allocations);
	}

	private List<UsePointResult.AllocationResult> applyUseAllocations(
		Map<Long, PointLot> lockedLotsById,
		List<LotAllocation> allocations,
		PointOperation operation,
		LocalDateTime transactionAt
	) {
		var allocationResults = new ArrayList<UsePointResult.AllocationResult>();
		for (var allocation : allocations) {
			var lot = lockedLotsById.get(allocation.pointLotId());
			if (lot == null) {
				throw new IllegalStateException("allocated lot must exist in locked candidates.");
			}
			lot.use(allocation.amount());
			var entry = pointLotEntryRepository.save(PointLotEntry.use(
				lot.getId(),
				operation.getId(),
				allocation.amount(),
				lot.getRemainingAmount(),
				transactionAt
			));
			allocationResults.add(new UsePointResult.AllocationResult(
				entry.getId(),
				operation.getId(),
				lot.getPointOperationId(),
				allocation.amount(),
				lot.getExpireDate(),
				lot.getEarnType() == EarnType.MANUAL
			));
		}
		return List.copyOf(allocationResults);
	}

	public UsePointResult replayIfSameRequest(Long operationId, UsePointCommand command) {
		var operation = pointOperationRepository.findById(operationId)
			.orElseThrow(this::requestIdAlreadyUsed);
		var wallet = pointWalletRepository.findById(operation.getWalletId())
			.orElseThrow(this::requestIdAlreadyUsed);
		if (operation.getTransactionType() != TransactionType.USE
			|| wallet.getUserId() != command.userId()
			|| !operation.getOrderId().equals(command.orderId())
			|| Math.abs(operation.getAmount()) != command.amount()) {
			throw requestIdAlreadyUsed();
		}
		var cancelledAmount = pointUseCancelRestorationRepository.sumRestoredAmountByUseOperationId(operationId);
		return new UsePointResult(
			operation.getId(),
			operation.getOrderId(),
			command.amount(),
			command.amount() - cancelledAmount,
			findAllocationResults(operationId),
			wallet.getAvailableBalance(),
			operation.getTransactionAt()
		);
	}

	private List<UsePointResult.AllocationResult> findAllocationResults(Long operationId) {
		var entries = pointLotEntryRepository.findByPointOperationIdAndTransactionTypeOrderByIdAsc(
			operationId,
			TransactionType.USE
		);
		if (entries.isEmpty()) {
			return List.of();
		}
		var lotIds = entries.stream().map(PointLotEntry::getPointLotId).distinct().toList();
		var lotsById = pointLotRepository.findAllById(lotIds).stream()
			.collect(Collectors.toMap(PointLot::getId, Function.identity()));
		return entries.stream()
			.map(entry -> {
				var lot = lotsById.get(entry.getPointLotId());
				if (lot == null) {
					throw requestIdAlreadyUsed();
				}
				return new UsePointResult.AllocationResult(
					entry.getId(),
					operationId,
					lot.getPointOperationId(),
					Math.abs(entry.getAmount()),
					lot.getExpireDate(),
					lot.getEarnType() == EarnType.MANUAL
				);
			})
			.toList();
	}

	private List<LotAllocation> allocate(
		UsePointCommand command,
		LocalDate currentDate,
		List<PointLot> lots,
		long availableBalance
	) {
		try {
			return allocateLots(lots, command.amount(), currentDate);
		} catch (IllegalStateException exception) {
			throw new PointApplicationException(
				PointErrorCode.POINT_BALANCE_NOT_ENOUGH,
				"사용 가능한 포인트가 부족합니다.",
				Map.of(
					"requestedAmount", command.amount(),
					"availableBalance", availableBalance
				)
			);
		}
	}

	private List<LotAllocation> allocateLots(List<PointLot> candidates, long amount, LocalDate currentDate) {
		if (amount <= 0) {
			throw new IllegalArgumentException("amount must be positive.");
		}

		var remainingAmount = amount;
		var allocations = new ArrayList<LotAllocation>();
		for (var candidate : candidates) {
			if (remainingAmount == 0) {
				break;
			}
			if (candidate.getRemainingAmount() <= 0 || !currentDate.isBefore(candidate.getExpireDate())) {
				continue;
			}
			var allocatedAmount = Math.min(remainingAmount, candidate.getRemainingAmount());
			allocations.add(new LotAllocation(candidate.getId(), allocatedAmount));
			remainingAmount -= allocatedAmount;
		}
		if (remainingAmount != 0) {
			throw new IllegalStateException("usable point lots are not enough.");
		}
		return List.copyOf(allocations);
	}

	private record LotAllocation(Long pointLotId, long amount) {
	}

	private record LockedUseAllocations(Map<Long, PointLot> lockedLotsById, List<LotAllocation> allocations) {
	}

	private void validateCommandFields(UsePointCommand command) {
		if (command.requestId() == null || command.requestId().isBlank()) {
			throw PointApplicationException.missingRequestId();
		}
		if (command.orderId() == null || command.orderId().isBlank()) {
			throw new PointApplicationException(PointErrorCode.POINT_ORDER_ALREADY_USED, "주문 ID는 필수입니다.");
		}
		if (command.amount() <= 0) {
			throw new PointApplicationException(PointErrorCode.INVALID_POINT_AMOUNT, "사용 금액은 1 이상이어야 합니다.");
		}
	}

	private PointApplicationException orderAlreadyUsed() {
		return new PointApplicationException(PointErrorCode.POINT_ORDER_ALREADY_USED, "이미 포인트 사용 처리된 주문입니다.");
	}

	private PointApplicationException requestIdAlreadyUsed() {
		return new PointApplicationException(PointErrorCode.REQUEST_ID_ALREADY_USED, "이미 사용된 requestId입니다.");
	}
}
