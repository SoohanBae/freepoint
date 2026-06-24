package com.soohan530.freepoint.point.application.service;

import com.soohan530.freepoint.point.application.command.EarnPointCommand;
import com.soohan530.freepoint.point.application.command.ManualEarnCommand;
import com.soohan530.freepoint.point.application.exception.PointApplicationException;
import com.soohan530.freepoint.point.application.exception.PointErrorCode;
import com.soohan530.freepoint.point.application.result.CommandExecutionResult;
import com.soohan530.freepoint.point.application.result.EarnPointResult;
import com.soohan530.freepoint.point.domain.model.PointLot;
import com.soohan530.freepoint.point.domain.model.PointLotEntry;
import com.soohan530.freepoint.point.domain.model.PointOperation;
import com.soohan530.freepoint.point.domain.model.PointWallet;
import com.soohan530.freepoint.point.domain.type.EarnType;
import com.soohan530.freepoint.point.domain.type.TransactionType;
import com.soohan530.freepoint.point.infrastructure.repository.PointLotEntryRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointLotRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointOperationRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointWalletRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.EnumSet;
import org.springframework.stereotype.Service;

@Service
public class EarnPointService {

	private static final EnumSet<EarnType> GENERAL_EARN_TYPES = EnumSet.of(
		EarnType.PURCHASE_REWARD,
		EarnType.REVIEW_REWARD,
		EarnType.EVENT
	);

	private final PointOperationRepository pointOperationRepository;
	private final PointLotRepository pointLotRepository;
	private final PointLotEntryRepository pointLotEntryRepository;
	private final PointWalletRepository pointWalletRepository;

	public EarnPointService(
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

	public EarnRequest prepareEarn(EarnPointCommand command, LocalDateTime transactionAt, LocalDate currentDate) {
		if (!GENERAL_EARN_TYPES.contains(command.earnType())) {
			throw new PointApplicationException(PointErrorCode.INVALID_EARN_TYPE, "일반 적립 유형이 아닙니다.");
		}
		var expireDate = resolveExpireDate(command.expireDate(), transactionAt, currentDate);
		return prepareEarn(
			command.requestId(),
			command.userId(),
			command.amount(),
			command.earnType(),
			expireDate,
			command.internalMemo(),
			"포인트 적립"
		);
	}

	public EarnRequest prepareManualEarn(ManualEarnCommand command, LocalDateTime transactionAt, LocalDate currentDate) {
		var expireDate = resolveExpireDate(command.expireDate(), transactionAt, currentDate);
		return prepareEarn(
			command.requestId(),
			command.userId(),
			command.amount(),
			EarnType.MANUAL,
			expireDate,
			command.internalMemo(),
			"관리자 수기 지급"
		);
	}

	private EarnRequest prepareEarn(
		String requestId,
		long userId,
		long amount,
		EarnType earnType,
		LocalDate expireDate,
		String internalMemo,
		String title
	) {
		validateCommandFields(requestId, amount, earnType);
		return new EarnRequest(requestId, userId, amount, earnType, expireDate, internalMemo, title);
	}

	public CommandExecutionResult<EarnPointResult> createEarn(
		PointWallet wallet,
		EarnRequest request,
		LocalDateTime transactionAt
	) {
		var balanceAfter = Math.addExact(wallet.getAvailableBalance(), request.amount());

		var operation = pointOperationRepository.saveAndFlush(PointOperation.earn(
			wallet.getId(),
			request.amount(),
			balanceAfter,
			request.title(),
			null,
			request.internalMemo(),
			transactionAt
		));
		var lot = pointLotRepository.saveAndFlush(PointLot.create(
			operation.getId(),
			wallet.getId(),
			request.amount(),
			request.earnType(),
			request.expireDate(),
			transactionAt
		));
		pointLotEntryRepository.save(PointLotEntry.earn(
			lot.getId(),
			operation.getId(),
			request.amount(),
			request.amount(),
			transactionAt
		));
		wallet.increase(request.amount(), request.expireDate());

		return new CommandExecutionResult<>(
			new EarnPointResult(
				operation.getId(),
				lot.getId(),
				wallet.getUserId(),
				request.amount(),
				request.earnType(),
				wallet.getAvailableBalance(),
				request.expireDate(),
				operation.getTransactionAt()
			),
			operation.getId()
		);
	}

	public EarnPointResult replayIfSameRequest(Long operationId, EarnRequest request) {
		var operation = pointOperationRepository.findById(operationId)
			.orElseThrow(() -> requestIdAlreadyUsed());
		var wallet = pointWalletRepository.findById(operation.getWalletId())
			.orElseThrow(() -> requestIdAlreadyUsed());
		var lot = pointLotRepository.findByPointOperationId(operationId)
			.orElseThrow(() -> requestIdAlreadyUsed());

		if (isDifferentRequest(operation, wallet, lot, request)) {
			throw requestIdAlreadyUsed();
		}
		return new EarnPointResult(
			operation.getId(),
			lot.getId(),
			wallet.getUserId(),
			request.amount(),
			request.earnType(),
			wallet.getAvailableBalance(),
			lot.getExpireDate(),
			operation.getTransactionAt()
		);
	}

	private boolean isDifferentRequest(
		PointOperation operation,
		PointWallet wallet,
		PointLot lot,
		EarnRequest request
	) {
		return operation.getTransactionType() != TransactionType.EARN
			|| wallet.getUserId() != request.userId()
			|| lot.getOriginalAmount() != request.amount()
			|| lot.getEarnType() != request.earnType()
			|| !lot.getExpireDate().equals(request.expireDate());
	}

	private LocalDate resolveExpireDate(LocalDate requestedExpireDate, LocalDateTime transactionAt,
		LocalDate currentDate) {
		var expireDate = requestedExpireDate != null ? requestedExpireDate : transactionAt.toLocalDate().plusDays(365);
		if (!expireDate.isAfter(currentDate) || !expireDate.isBefore(currentDate.plusYears(5))) {
			throw new PointApplicationException(PointErrorCode.INVALID_EXPIRE_DATE, "만료일은 1일 이상 5년 미만이어야 합니다.");
		}
		return expireDate;
	}

	private void validateCommandFields(String requestId, long amount, EarnType earnType) {
		if (requestId == null || requestId.isBlank()) {
			throw PointApplicationException.missingRequestId();
		}
		if (amount <= 0) {
			throw new PointApplicationException(PointErrorCode.INVALID_POINT_AMOUNT, "적립 금액은 1 이상이어야 합니다.");
		}
		if (earnType == null) {
			throw new PointApplicationException(PointErrorCode.INVALID_EARN_TYPE, "적립 유형은 필수입니다.");
		}
	}

	private PointApplicationException requestIdAlreadyUsed() {
		return new PointApplicationException(PointErrorCode.REQUEST_ID_ALREADY_USED, "이미 사용된 requestId입니다.");
	}

	public record EarnRequest(
		String requestId,
		long userId,
		long amount,
		EarnType earnType,
		LocalDate expireDate,
		String internalMemo,
		String title
	) {
	}
}
