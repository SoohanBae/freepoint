package com.soohan530.freepoint.point.domain.model;

import com.soohan530.freepoint.point.domain.type.EarnType;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Objects;
import lombok.Getter;

@Entity
@Table(
	name = "point_lot",
	uniqueConstraints = @UniqueConstraint(name = "uk_point_lot_operation", columnNames = "point_operation_id"),
	indexes = {
		@Index(name = "idx_point_lot_use_priority", columnList = "wallet_id,earn_type,expire_date,earn_at,id"),
		@Index(name = "idx_point_lot_expiration", columnList = "wallet_id,expire_date,id")
	}
)
@Getter
public class PointLot extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "id")
	private Long id;

	@Column(name = "point_operation_id", nullable = false)
	private Long pointOperationId;

	@Column(name = "wallet_id", nullable = false)
	private Long walletId;

	@Column(name = "original_amount", nullable = false)
	private long originalAmount;

	@Column(name = "remaining_amount", nullable = false)
	private long remainingAmount;

	@Enumerated(EnumType.STRING)
	@Column(name = "earn_type", nullable = false, length = 40)
	private EarnType earnType;

	@Column(name = "expire_date", nullable = false)
	private LocalDate expireDate;

	@Column(name = "earn_at", nullable = false)
	private LocalDateTime earnAt;

	protected PointLot() {
	}

	private PointLot(Long pointOperationId, Long walletId, long originalAmount, EarnType earnType, LocalDate expireDate,
		LocalDateTime earnAt) {
		this.pointOperationId = Objects.requireNonNull(pointOperationId, "pointOperationId must not be null.");
		this.walletId = Objects.requireNonNull(walletId, "walletId must not be null.");
		this.originalAmount = requirePositive(originalAmount, "originalAmount");
		this.remainingAmount = originalAmount;
		this.earnType = Objects.requireNonNull(earnType, "earnType must not be null.");
		this.expireDate = Objects.requireNonNull(expireDate, "expireDate must not be null.");
		this.earnAt = Objects.requireNonNull(earnAt, "earnAt must not be null.");
	}

	public static PointLot create(Long pointOperationId, Long walletId, long originalAmount, EarnType earnType,
		LocalDate expireDate, LocalDateTime earnAt) {
		return new PointLot(pointOperationId, walletId, originalAmount, earnType, expireDate, earnAt);
	}

	public void use(long amount) {
		decreaseRemaining(amount);
	}

	public void cancelEarn(long amount) {
		decreaseRemaining(amount);
	}

	public void restore(long amount) {
		requirePositive(amount, "amount");
		var restoredAmount = Math.addExact(this.remainingAmount, amount);
		if (restoredAmount > this.originalAmount) {
			throw new IllegalStateException("remainingAmount cannot exceed originalAmount.");
		}
		this.remainingAmount = restoredAmount;
	}

	public void expireRemaining() {
		this.remainingAmount = 0;
	}

	private void decreaseRemaining(long amount) {
		requirePositive(amount, "amount");
		if (this.remainingAmount < amount) {
			throw new IllegalStateException("remainingAmount cannot be negative.");
		}
		this.remainingAmount -= amount;
	}

	private static long requirePositive(long amount, String fieldName) {
		if (amount <= 0) {
			throw new IllegalArgumentException(fieldName + " must be positive.");
		}
		return amount;
	}
}
