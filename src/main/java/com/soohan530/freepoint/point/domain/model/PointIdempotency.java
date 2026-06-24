package com.soohan530.freepoint.point.domain.model;

import com.soohan530.freepoint.point.domain.type.TransactionType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Column;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.util.Objects;
import lombok.Getter;

@Entity
@Table(
	name = "point_idempotency",
	uniqueConstraints = {
		@UniqueConstraint(
			name = "uk_point_idempotency_scope_request",
			columnNames = {"transaction_type", "request_id"}
		),
		@UniqueConstraint(name = "uk_point_idempotency_operation", columnNames = "point_operation_id")
	}
)
@Getter
public class PointIdempotency extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "id")
	private Long id;

	@Enumerated(EnumType.STRING)
	@Column(name = "transaction_type", nullable = false, length = 30)
	private TransactionType transactionType;

	@Column(name = "request_id", nullable = false, length = 64)
	private String requestId;

	@Column(name = "point_operation_id", nullable = false)
	private Long pointOperationId;

	protected PointIdempotency() {
	}

	private PointIdempotency(TransactionType transactionType, String requestId, Long pointOperationId) {
		this.transactionType = Objects.requireNonNull(transactionType, "transactionType must not be null.");
		this.requestId = requireText(requestId, "requestId");
		this.pointOperationId = Objects.requireNonNull(pointOperationId, "pointOperationId must not be null.");
	}

	public static PointIdempotency create(TransactionType transactionType, String requestId, Long pointOperationId) {
		return new PointIdempotency(transactionType, requestId, pointOperationId);
	}

	private static String requireText(String value, String fieldName) {
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException(fieldName + " must not be blank.");
		}
		return value;
	}
}
