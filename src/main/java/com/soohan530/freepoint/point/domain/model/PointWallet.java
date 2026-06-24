package com.soohan530.freepoint.point.domain.model;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Column;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDate;
import lombok.Getter;

@Entity
@Table(
	name = "point_wallet",
	uniqueConstraints = @UniqueConstraint(name = "uk_point_wallet_user_id", columnNames = "user_id"),
	indexes = @Index(name = "idx_point_wallet_next_expire", columnList = "next_expire_date,id")
)
@Getter
public class PointWallet extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "id")
	private Long id;

	@Column(name = "user_id", nullable = false)
	private long userId;

	@Column(name = "available_balance", nullable = false)
	private long availableBalance;

	@Column(name = "next_expire_date")
	private LocalDate nextExpireDate;

	protected PointWallet() {
	}

	private PointWallet(long userId) {
		this.userId = userId;
	}

	public static PointWallet create(long userId) {
		return new PointWallet(userId);
	}

	public void increase(long amount, LocalDate nextExpireDate) {
		requirePositive(amount, "amount");
		this.availableBalance = Math.addExact(this.availableBalance, amount);
		if (nextExpireDate != null && (this.nextExpireDate == null || nextExpireDate.isBefore(this.nextExpireDate))) {
			this.nextExpireDate = nextExpireDate;
		}
	}

	public void decrease(long amount) {
		requirePositive(amount, "amount");
		if (this.availableBalance < amount) {
			throw new IllegalStateException("availableBalance cannot be negative.");
		}
		this.availableBalance -= amount;
	}

	public void refreshNextExpireDate(LocalDate nextExpireDate) {
		this.nextExpireDate = nextExpireDate;
	}

	private static void requirePositive(long amount, String fieldName) {
		if (amount <= 0) {
			throw new IllegalArgumentException(fieldName + " must be positive.");
		}
	}
}
