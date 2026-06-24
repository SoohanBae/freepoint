package com.soohan530.freepoint.point.application.service;

import com.soohan530.freepoint.point.application.result.CreateWalletResult;
import com.soohan530.freepoint.point.domain.model.PointWallet;
import com.soohan530.freepoint.point.infrastructure.repository.PointWalletRepository;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class PointWalletService {

	private final PointWalletRepository pointWalletRepository;
	private final TransactionTemplate transactionTemplate;

	public PointWalletService(PointWalletRepository pointWalletRepository, TransactionTemplate transactionTemplate) {
		this.pointWalletRepository = pointWalletRepository;
		this.transactionTemplate = transactionTemplate;
	}

	public CreateWalletResult createWalletIfAbsent(long userId) {
		try {
			return transactionTemplate.execute(status -> {
				var existingWallet = pointWalletRepository.findByUserId(userId);
				if (existingWallet.isPresent()) {
					return toResult(existingWallet.get(), false);
				}
				var createdWallet = pointWalletRepository.saveAndFlush(PointWallet.create(userId));
				return toResult(createdWallet, true);
			});
		} catch (DataIntegrityViolationException exception) {
			return findWalletAfterDuplicate(userId)
				.map(wallet -> toResult(wallet, false))
				.orElseThrow(() -> exception);
		}
	}

	private Optional<PointWallet> findWalletAfterDuplicate(long userId) {
		return transactionTemplate.execute(status -> pointWalletRepository.findByUserId(userId));
	}

	private CreateWalletResult toResult(PointWallet wallet, boolean created) {
		return new CreateWalletResult(
			wallet.getId(),
			wallet.getUserId(),
			wallet.getAvailableBalance(),
			wallet.getNextExpireDate(),
			created
		);
	}
}
