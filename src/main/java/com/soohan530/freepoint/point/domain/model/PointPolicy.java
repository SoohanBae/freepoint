package com.soohan530.freepoint.point.domain.model;

import com.soohan530.freepoint.point.domain.type.PolicyKey;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Column;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.Objects;
import lombok.Getter;

@Entity
@Table(
	name = "point_policy",
	indexes = @Index(name = "idx_point_policy_effective", columnList = "policy_key,effective_from")
)
@Getter
public class PointPolicy extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "id")
	private Long id;

	@Enumerated(EnumType.STRING)
	@Column(name = "policy_key", nullable = false, length = 40)
	private PolicyKey policyKey;

	@Column(name = "policy_value", nullable = false)
	private long policyValue;

	@Column(name = "effective_from", nullable = false)
	private LocalDateTime effectiveFrom;

	@Column(name = "effective_to")
	private LocalDateTime effectiveTo;

	@Column(name = "description", length = 200)
	private String description;

	protected PointPolicy() {
	}

	private PointPolicy(PolicyKey policyKey, long policyValue, LocalDateTime effectiveFrom, LocalDateTime effectiveTo,
		String description) {
		this.policyKey = Objects.requireNonNull(policyKey, "policyKey must not be null.");
		this.policyValue = requirePositive(policyValue, "policyValue");
		this.effectiveFrom = Objects.requireNonNull(effectiveFrom, "effectiveFrom must not be null.");
		this.effectiveTo = effectiveTo;
		this.description = description;
		if (effectiveTo != null && !effectiveFrom.isBefore(effectiveTo)) {
			throw new IllegalArgumentException("effectiveFrom must be before effectiveTo.");
		}
	}

	public static PointPolicy create(PolicyKey policyKey, long policyValue, LocalDateTime effectiveFrom,
		LocalDateTime effectiveTo, String description) {
		return new PointPolicy(policyKey, policyValue, effectiveFrom, effectiveTo, description);
	}

	private static long requirePositive(long amount, String fieldName) {
		if (amount <= 0) {
			throw new IllegalArgumentException(fieldName + " must be positive.");
		}
		return amount;
	}
}
