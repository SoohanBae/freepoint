package com.soohan530.freepoint.point.domain.model;

import com.soohan530.freepoint.point.domain.type.TransactionType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Column;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import java.util.Objects;
import lombok.Getter;

@Entity
@Table(
	name = "point_lot_entry",
	uniqueConstraints = @UniqueConstraint(
		name = "uk_point_lot_entry_target_type",
		columnNames = {"point_operation_id", "point_lot_id", "transaction_type"}
	),
	indexes = {
		@Index(name = "idx_point_lot_entry_journal", columnList = "point_lot_id,id"),
		@Index(name = "idx_point_lot_entry_type", columnList = "point_lot_id,transaction_type,id")
	}
)
@Getter
public class PointLotEntry extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "id")
	private Long id;

	@Column(name = "point_lot_id", nullable = false)
	private Long pointLotId;

	@Column(name = "point_operation_id", nullable = false)
	private Long pointOperationId;

	@Enumerated(EnumType.STRING)
	@Column(name = "transaction_type", nullable = false, length = 30)
	private TransactionType transactionType;

	@Column(name = "amount", nullable = false)
	private long amount;

	@Column(name = "lot_balance_after", nullable = false)
	private long lotBalanceAfter;

	@Column(name = "transaction_at", nullable = false)
	private LocalDateTime transactionAt;

	protected PointLotEntry() {
	}

	private PointLotEntry(Long pointLotId, Long pointOperationId, TransactionType transactionType, long amount,
		long lotBalanceAfter, LocalDateTime transactionAt) {
		this.pointLotId = Objects.requireNonNull(pointLotId, "pointLotId must not be null.");
		this.pointOperationId = Objects.requireNonNull(pointOperationId, "pointOperationId must not be null.");
		this.transactionType = Objects.requireNonNull(transactionType, "transactionType must not be null.");
		this.amount = requireNonZeroAmount(transactionType, amount);
		this.lotBalanceAfter = requireNotNegative(lotBalanceAfter, "lotBalanceAfter");
		this.transactionAt = Objects.requireNonNull(transactionAt, "transactionAt must not be null.");
	}

	public static PointLotEntry earn(Long pointLotId, Long pointOperationId, long amount, long lotBalanceAfter,
		LocalDateTime transactionAt) {
		return new PointLotEntry(pointLotId, pointOperationId, TransactionType.EARN, amount, lotBalanceAfter,
			transactionAt);
	}

	public static PointLotEntry earnCancel(Long pointLotId, Long pointOperationId, long amount, long lotBalanceAfter,
		LocalDateTime transactionAt) {
		return new PointLotEntry(pointLotId, pointOperationId, TransactionType.EARN_CANCEL,
			-requirePositive(amount, "amount"), lotBalanceAfter, transactionAt);
	}

	public static PointLotEntry use(Long pointLotId, Long pointOperationId, long amount, long lotBalanceAfter,
		LocalDateTime transactionAt) {
		return new PointLotEntry(pointLotId, pointOperationId, TransactionType.USE,
			-requirePositive(amount, "amount"), lotBalanceAfter, transactionAt);
	}

	public static PointLotEntry useCancel(Long pointLotId, Long pointOperationId, long amount, long lotBalanceAfter,
		LocalDateTime transactionAt) {
		return new PointLotEntry(pointLotId, pointOperationId, TransactionType.USE_CANCEL, amount, lotBalanceAfter,
			transactionAt);
	}

	public static PointLotEntry expire(Long pointLotId, Long pointOperationId, long amount, long lotBalanceAfter,
		LocalDateTime transactionAt) {
		return new PointLotEntry(pointLotId, pointOperationId, TransactionType.EXPIRE,
			-requirePositive(amount, "amount"), lotBalanceAfter, transactionAt);
	}

	private static long requireNonZeroAmount(TransactionType transactionType, long amount) {
		if (amount == 0) {
			throw new IllegalArgumentException("amount must not be zero.");
		}
		if ((transactionType == TransactionType.EARN || transactionType == TransactionType.USE_CANCEL) && amount < 0) {
			throw new IllegalArgumentException(transactionType + " amount must be positive.");
		}
		if ((transactionType == TransactionType.EARN_CANCEL || transactionType == TransactionType.USE
			|| transactionType == TransactionType.EXPIRE) && amount > 0) {
			throw new IllegalArgumentException(transactionType + " amount must be negative.");
		}
		return amount;
	}

	private static long requirePositive(long amount, String fieldName) {
		if (amount <= 0) {
			throw new IllegalArgumentException(fieldName + " must be positive.");
		}
		return amount;
	}

	private static long requireNotNegative(long amount, String fieldName) {
		if (amount < 0) {
			throw new IllegalArgumentException(fieldName + " must not be negative.");
		}
		return amount;
	}
}
