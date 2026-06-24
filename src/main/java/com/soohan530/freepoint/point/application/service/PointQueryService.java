package com.soohan530.freepoint.point.application.service;

import com.soohan530.freepoint.point.application.exception.PointApplicationException;
import com.soohan530.freepoint.point.application.exception.PointErrorCode;
import com.soohan530.freepoint.point.application.result.BalanceResult;
import com.soohan530.freepoint.point.infrastructure.repository.PointLotRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointWalletRepository;
import java.time.LocalDate;
import org.springframework.stereotype.Service;

@Service
public class PointQueryService {

	private final PointWalletRepository pointWalletRepository;
	private final PointLotRepository pointLotRepository;

	public PointQueryService(
		PointWalletRepository pointWalletRepository,
		PointLotRepository pointLotRepository
	) {
		this.pointWalletRepository = pointWalletRepository;
		this.pointLotRepository = pointLotRepository;
	}

	public boolean isExpirationSettlementNeeded(long userId, LocalDate currentDate) {
		return pointWalletRepository.findByUserId(userId)
			.map(wallet -> wallet.getNextExpireDate() != null && !wallet.getNextExpireDate().isAfter(currentDate))
			.orElse(false);
	}

	public BalanceResult getBalance(long userId, LocalDate currentDate) {
		var wallet = pointWalletRepository.findByUserId(userId)
			.orElseThrow(this::walletNotReady);

		var expiringAmount = pointLotRepository.sumExpiringAmountUntil(
			wallet.getId(),
			currentDate,
			currentDate.plusDays(30)
		);

		return new BalanceResult(
			wallet.getUserId(),
			wallet.getAvailableBalance(),
			wallet.getNextExpireDate(),
			expiringAmount
		);
	}

	private PointApplicationException walletNotReady() {
		return new PointApplicationException(PointErrorCode.POINT_WALLET_NOT_READY, "포인트 지갑이 준비되지 않았습니다.");
	}
}
