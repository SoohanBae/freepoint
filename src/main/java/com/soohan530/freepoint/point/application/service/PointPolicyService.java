package com.soohan530.freepoint.point.application.service;

import com.soohan530.freepoint.point.application.exception.PointApplicationException;
import com.soohan530.freepoint.point.application.exception.PointErrorCode;
import com.soohan530.freepoint.point.domain.model.PointPolicy;
import com.soohan530.freepoint.point.domain.model.PointWallet;
import com.soohan530.freepoint.point.domain.type.PolicyKey;
import com.soohan530.freepoint.point.infrastructure.repository.PointPolicyRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class PointPolicyService {

	private final PointPolicyRepository pointPolicyRepository;

	public PointPolicyService(PointPolicyRepository pointPolicyRepository) {
		this.pointPolicyRepository = pointPolicyRepository;
	}

	public void validateEarnAmount(long amount, LocalDateTime transactionAt) {
		if (amount <= 0) {
			throw new PointApplicationException(PointErrorCode.INVALID_POINT_AMOUNT, "적립 금액은 1 이상이어야 합니다.");
		}
		var maxEarnAmount = findSinglePolicyValue(PolicyKey.MAX_EARN_AMOUNT_PER_REQUEST, transactionAt);
		if (amount > maxEarnAmount) {
			throw new PointApplicationException(
				PointErrorCode.POINT_POLICY_VIOLATION,
				"포인트 정책 한도를 초과했습니다.",
				Map.of(
					"policy", PolicyKey.MAX_EARN_AMOUNT_PER_REQUEST.name(),
					"requestedAmount", amount,
					"policyLimit", maxEarnAmount
				)
			);
		}
	}

	public void validateEarn(PointWallet wallet, long amount, LocalDateTime transactionAt) {
		validateEarnAmount(amount, transactionAt);
		validateBalanceLimit(Math.addExact(wallet.getAvailableBalance(), amount), transactionAt);
	}

	public void validateBalanceLimit(long balanceAfter, LocalDateTime transactionAt) {
		var maxBalance = findSinglePolicyValue(PolicyKey.MAX_BALANCE_PER_USER, transactionAt);
		if (balanceAfter > maxBalance) {
			throw new PointApplicationException(
				PointErrorCode.POINT_POLICY_VIOLATION,
				"포인트 정책 한도를 초과했습니다.",
				Map.of(
					"policy", PolicyKey.MAX_BALANCE_PER_USER.name(),
					"requestedAmount", balanceAfter,
					"policyLimit", maxBalance
				)
			);
		}
	}

	public LocalDate resolveUseCancelExpiredRestoreExpireDate(LocalDate currentDate, LocalDateTime transactionAt) {
		var restoreDays = findSinglePolicyValue(PolicyKey.USE_CANCEL_EXPIRED_RESTORE_DAYS, transactionAt);
		return currentDate.plusDays(restoreDays);
	}

	private long findSinglePolicyValue(PolicyKey policyKey, LocalDateTime transactionAt) {
		var policies = pointPolicyRepository.findEffectivePolicies(policyKey, transactionAt);
		if (policies.size() != 1) {
			throw new PointApplicationException(
				PointErrorCode.POINT_POLICY_CONFIGURATION_INVALID,
				"유효한 포인트 정책은 정확히 하나여야 합니다."
			);
		}
		return policies.stream()
			.findFirst()
			.map(PointPolicy::getPolicyValue)
			.orElseThrow();
	}
}
