package com.soohan530.freepoint.point.application.service;

import com.soohan530.freepoint.point.domain.model.PointIdempotency;
import com.soohan530.freepoint.point.domain.type.TransactionType;
import com.soohan530.freepoint.point.infrastructure.repository.PointIdempotencyRepository;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class IdempotencyService {

	private final PointIdempotencyRepository pointIdempotencyRepository;

	public IdempotencyService(PointIdempotencyRepository pointIdempotencyRepository) {
		this.pointIdempotencyRepository = pointIdempotencyRepository;
	}

	public Optional<Long> findExistingOperationId(TransactionType transactionType, String requestId) {
		return pointIdempotencyRepository.findByTransactionTypeAndRequestId(transactionType, requestId)
			.map(PointIdempotency::getPointOperationId);
	}

	public void saveResult(TransactionType transactionType, String requestId, Long pointOperationId) {
		pointIdempotencyRepository.saveAndFlush(PointIdempotency.create(transactionType, requestId, pointOperationId));
	}
}
