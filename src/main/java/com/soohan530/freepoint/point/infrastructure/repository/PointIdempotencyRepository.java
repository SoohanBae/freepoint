package com.soohan530.freepoint.point.infrastructure.repository;

import com.soohan530.freepoint.point.domain.model.PointIdempotency;
import com.soohan530.freepoint.point.domain.type.TransactionType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PointIdempotencyRepository extends JpaRepository<PointIdempotency, Long> {

	Optional<PointIdempotency> findByTransactionTypeAndRequestId(TransactionType transactionType, String requestId);
}
