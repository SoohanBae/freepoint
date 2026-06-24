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
import java.time.LocalDateTime;
import java.util.Objects;
import lombok.Getter;

@Entity
@Table(
	name = "point_operation",
	uniqueConstraints = @UniqueConstraint(name = "uk_point_operation_order_id", columnNames = "order_id")
)
@Getter
public class PointOperation extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "id")
	private Long id;

	@Column(name = "wallet_id", nullable = false)
	private Long walletId;

	@Enumerated(EnumType.STRING)
	@Column(name = "transaction_type", nullable = false, length = 30)
	private TransactionType transactionType;

	@Column(name = "amount", nullable = false)
	private long amount;

	@Column(name = "balance_after", nullable = false)
	private long balanceAfter;

	@Column(name = "title", nullable = false, length = 100)
	private String title;

	@Column(name = "display_description", length = 200)
	private String displayDescription;

	@Column(name = "internal_memo", length = 500)
	private String internalMemo;

	@Column(name = "order_id", length = 64)
	private String orderId;

	@Column(name = "transaction_at", nullable = false)
	private LocalDateTime transactionAt;

	protected PointOperation() {
	}

	private PointOperation(Long walletId, TransactionType transactionType, long amount, long balanceAfter, String title,
		String displayDescription, String internalMemo, String orderId, LocalDateTime transactionAt) {
		this.walletId = Objects.requireNonNull(walletId, "walletId must not be null.");
		this.transactionType = Objects.requireNonNull(transactionType, "transactionType must not be null.");
		this.amount = requireNonZeroAmount(transactionType, amount);
		this.balanceAfter = requireNotNegative(balanceAfter, "balanceAfter");
		this.title = requireText(title, "title");
		this.displayDescription = displayDescription;
		this.internalMemo = internalMemo;
		this.orderId = orderId;
		this.transactionAt = Objects.requireNonNull(transactionAt, "transactionAt must not be null.");
	}

	public static PointOperation earn(Long walletId, long amount, long balanceAfter, String title,
		String displayDescription, String internalMemo, LocalDateTime transactionAt) {
		return new PointOperation(walletId, TransactionType.EARN, amount, balanceAfter, title, displayDescription,
			internalMemo, null, transactionAt);
	}

	public static PointOperation earnCancel(Long walletId, long amount, long balanceAfter, String title,
		String displayDescription, String internalMemo, LocalDateTime transactionAt) {
		return new PointOperation(walletId, TransactionType.EARN_CANCEL, -requirePositive(amount, "amount"),
			balanceAfter, title, displayDescription, internalMemo, null, transactionAt);
	}

	public static PointOperation use(Long walletId, long amount, long balanceAfter, String title,
		String displayDescription, String internalMemo, String orderId, LocalDateTime transactionAt) {
		return new PointOperation(walletId, TransactionType.USE, -requirePositive(amount, "amount"), balanceAfter,
			title, displayDescription, internalMemo, requireText(orderId, "orderId"), transactionAt);
	}

	public static PointOperation useCancel(Long walletId, long amount, long balanceAfter, String title,
		String displayDescription, String internalMemo, LocalDateTime transactionAt) {
		return new PointOperation(walletId, TransactionType.USE_CANCEL, amount, balanceAfter, title, displayDescription,
			internalMemo, null, transactionAt);
	}

	public static PointOperation expire(Long walletId, long amount, long balanceAfter, String title,
		String displayDescription, String internalMemo, LocalDateTime transactionAt) {
		return new PointOperation(walletId, TransactionType.EXPIRE, -requirePositive(amount, "amount"), balanceAfter,
			title, displayDescription, internalMemo, null, transactionAt);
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

	private static String requireText(String value, String fieldName) {
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException(fieldName + " must not be blank.");
		}
		return value;
	}
}
