package com.soohan530.freepoint.point.application.service;

import com.soohan530.freepoint.point.application.command.CancelEarnCommand;
import com.soohan530.freepoint.point.application.exception.PointApplicationException;
import com.soohan530.freepoint.point.application.exception.PointErrorCode;
import com.soohan530.freepoint.point.application.result.CancelEarnResult;
import com.soohan530.freepoint.point.application.result.CommandExecutionResult;
import com.soohan530.freepoint.point.domain.model.PointLot;
import com.soohan530.freepoint.point.domain.model.PointLotEntry;
import com.soohan530.freepoint.point.domain.model.PointOperation;
import com.soohan530.freepoint.point.domain.model.PointWallet;
import com.soohan530.freepoint.point.domain.type.TransactionType;
import com.soohan530.freepoint.point.infrastructure.repository.PointLotEntryRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointLotRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointOperationRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointWalletRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;

@Service
public class CancelEarnService {

	private final PointOperationRepository pointOperationRepository;
	private final PointLotRepository pointLotRepository;
	private final PointLotEntryRepository pointLotEntryRepository;
	private final PointWalletRepository pointWalletRepository;

	public CancelEarnService(
		PointOperationRepository pointOperationRepository,
		PointLotRepository pointLotRepository,
		PointLotEntryRepository pointLotEntryRepository,
		PointWalletRepository pointWalletRepository
	) {
		this.pointOperationRepository = pointOperationRepository;
		this.pointLotRepository = pointLotRepository;
		this.pointLotEntryRepository = pointLotEntryRepository;
		this.pointWalletRepository = pointWalletRepository;
	}

	public void validateCancelCommand(CancelEarnCommand command) {
		validateCommandFields(command);
	}

	public CommandExecutionResult<CancelEarnResult> createCancel(
		PointWallet wallet,
		CancelEarnCommand command,
		LocalDateTime transactionAt,
		LocalDate currentDate
	) {
		var lot = pointLotRepository.findByPointOperationIdForUpdate(command.earnOperationId())
			.orElseThrow(this::operationNotFound);
		var earnOperation = pointOperationRepository.findById(command.earnOperationId())
			.orElseThrow(this::operationNotFound);
			
		if (earnOperation.getTransactionType() != TransactionType.EARN || !lot.getWalletId().equals(wallet.getId())) {
			throw operationNotFound();
		}
		if (pointLotEntryRepository.existsByPointLotIdAndTransactionType(lot.getId(), TransactionType.USE)) {
			throw new PointApplicationException(PointErrorCode.POINT_EARN_ALREADY_USED, "사용 이력이 있는 적립은 취소할 수 없습니다.");
		}
		if (!currentDate.isBefore(lot.getExpireDate())) {
			throw new PointApplicationException(PointErrorCode.POINT_EARN_EXPIRED, "만료된 적립은 취소할 수 없습니다.");
		}
		if (command.amount() > lot.getRemainingAmount()) {
			throw new PointApplicationException(PointErrorCode.POINT_CANCEL_AMOUNT_EXCEEDED, "취소 가능 금액을 초과했습니다.");
		}

		var balanceAfter = wallet.getAvailableBalance() - command.amount();
		var operation = pointOperationRepository.saveAndFlush(PointOperation.earnCancel(
			wallet.getId(),
			command.amount(),
			balanceAfter,
			"포인트 적립 취소",
			null,
			command.internalMemo(),
			transactionAt
		));
		lot.cancelEarn(command.amount());
		pointLotEntryRepository.saveAndFlush(PointLotEntry.earnCancel(
			lot.getId(),
			operation.getId(),
			command.amount(),
			lot.getRemainingAmount(),
			transactionAt
		));
		wallet.decrease(command.amount());
		wallet.refreshNextExpireDate(pointLotRepository.findNextUsableExpireDate(wallet.getId(), currentDate).orElse(null));

		var cumulativeCancelledAmount = lot.getOriginalAmount() - lot.getRemainingAmount();
		return new CommandExecutionResult<>(
			new CancelEarnResult(
				operation.getId(),
				command.earnOperationId(),
				command.amount(),
				cumulativeCancelledAmount,
				lot.getRemainingAmount(),
				wallet.getAvailableBalance(),
				operation.getTransactionAt()
			),
			operation.getId()
		);
	}

	public CancelEarnResult replayIfSameRequest(Long operationId, CancelEarnCommand command) {
		var operation = pointOperationRepository.findById(operationId)
			.orElseThrow(this::requestIdAlreadyUsed);
		var wallet = pointWalletRepository.findById(operation.getWalletId())
			.orElseThrow(this::requestIdAlreadyUsed);
		var entries = pointLotEntryRepository.findByPointOperationIdAndTransactionTypeOrderByIdAsc(
			operationId,
			TransactionType.EARN_CANCEL
		);
		if (entries.size() != 1) {
			throw requestIdAlreadyUsed();
		}
		var lot = pointLotRepository.findById(entries.getFirst().getPointLotId())
			.orElseThrow(this::requestIdAlreadyUsed);
		if (operation.getTransactionType() != TransactionType.EARN_CANCEL
			|| wallet.getUserId() != command.userId()
			|| !lot.getPointOperationId().equals(command.earnOperationId())
			|| Math.abs(operation.getAmount()) != command.amount()) {
			throw requestIdAlreadyUsed();
		}
		var cumulativeCancelledAmount = lot.getOriginalAmount() - lot.getRemainingAmount();
		return new CancelEarnResult(
			operation.getId(),
			command.earnOperationId(),
			command.amount(),
			cumulativeCancelledAmount,
			lot.getRemainingAmount(),
			wallet.getAvailableBalance(),
			operation.getTransactionAt()
		);
	}

	private void validateCommandFields(CancelEarnCommand command) {
		if (command.requestId() == null || command.requestId().isBlank()) {
			throw PointApplicationException.missingRequestId();
		}
		if (command.amount() <= 0) {
			throw new PointApplicationException(PointErrorCode.INVALID_POINT_AMOUNT, "취소 금액은 1 이상이어야 합니다.");
		}
	}

	private PointApplicationException operationNotFound() {
		return new PointApplicationException(PointErrorCode.POINT_OPERATION_NOT_FOUND, "대상 적립 거래를 찾을 수 없습니다.");
	}

	private PointApplicationException requestIdAlreadyUsed() {
		return new PointApplicationException(PointErrorCode.REQUEST_ID_ALREADY_USED, "이미 사용된 requestId입니다.");
	}
}
