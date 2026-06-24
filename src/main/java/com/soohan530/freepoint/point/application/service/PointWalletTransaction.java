package com.soohan530.freepoint.point.application.service;

import com.soohan530.freepoint.point.application.exception.PointApplicationException;
import com.soohan530.freepoint.point.application.exception.PointErrorCode;
import com.soohan530.freepoint.point.domain.model.PointWallet;
import com.soohan530.freepoint.point.infrastructure.repository.PointWalletRepository;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class PointWalletTransaction {

	private final PointWalletRepository pointWalletRepository;
	private final TransactionTemplate transactionTemplate;

	public PointWalletTransaction(
		PointWalletRepository pointWalletRepository,
		TransactionTemplate transactionTemplate
	) {
		this.pointWalletRepository = pointWalletRepository;
		this.transactionTemplate = transactionTemplate;
	}

	public <T> T executeByUserId(long userId, Function<PointWallet, T> action) {
		return transactionTemplate.execute(status -> {
			var wallet = pointWalletRepository.findByUserIdForUpdate(userId)
				.orElseThrow(() -> new PointApplicationException(
					PointErrorCode.POINT_WALLET_NOT_READY,
					"포인트 지갑이 준비되지 않았습니다."
				));
			return action.apply(wallet);
		});
	}

	public <T> T executeByWalletId(Long walletId, Function<PointWallet, T> action) {
		return transactionTemplate.execute(status -> {
			var wallet = pointWalletRepository.findByIdForUpdate(walletId)
				.orElseThrow(() -> new PointApplicationException(
					PointErrorCode.POINT_WALLET_NOT_READY,
					"포인트 지갑이 준비되지 않았습니다."
				));
			return action.apply(wallet);
		});
	}
}
