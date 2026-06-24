package com.soohan530.freepoint.point.domain.model;

import jakarta.persistence.Entity;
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
	name = "point_use_cancel_restoration",
	uniqueConstraints = {
		@UniqueConstraint(
			name = "uk_point_restoration_source",
			columnNames = {"use_cancel_operation_id", "source_use_lot_entry_id"}
		),
		@UniqueConstraint(name = "uk_point_restoration_restore_entry", columnNames = "restore_lot_entry_id"),
		@UniqueConstraint(name = "uk_point_restoration_expire_entry", columnNames = "expire_lot_entry_id")
	},
	indexes = @Index(name = "idx_point_restoration_source", columnList = "source_use_lot_entry_id,restoration_at")
)
@Getter
public class PointUseCancelRestoration extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "id")
	private Long id;

	@Column(name = "use_cancel_operation_id", nullable = false)
	private Long useCancelOperationId;

	@Column(name = "source_use_lot_entry_id", nullable = false)
	private Long sourceUseLotEntryId;

	@Column(name = "restore_lot_entry_id", nullable = false)
	private Long restoreLotEntryId;

	@Column(name = "expire_lot_entry_id")
	private Long expireLotEntryId;

	@Column(name = "new_lot_id")
	private Long newLotId;

	@Column(name = "restoration_at", nullable = false)
	private LocalDateTime restorationAt;

	protected PointUseCancelRestoration() {
	}

	private PointUseCancelRestoration(Long useCancelOperationId, Long sourceUseLotEntryId, Long restoreLotEntryId,
		Long expireLotEntryId, Long newLotId, LocalDateTime restorationAt) {
		this.useCancelOperationId = Objects.requireNonNull(useCancelOperationId,
			"useCancelOperationId must not be null.");
		this.sourceUseLotEntryId = Objects.requireNonNull(sourceUseLotEntryId,
			"sourceUseLotEntryId must not be null.");
		this.restoreLotEntryId = Objects.requireNonNull(restoreLotEntryId, "restoreLotEntryId must not be null.");
		this.expireLotEntryId = expireLotEntryId;
		this.newLotId = newLotId;
		this.restorationAt = Objects.requireNonNull(restorationAt, "restorationAt must not be null.");
		if ((expireLotEntryId == null) != (newLotId == null)) {
			throw new IllegalArgumentException("expireLotEntryId and newLotId must be both null or both present.");
		}
	}

	public static PointUseCancelRestoration originalLot(Long useCancelOperationId, Long sourceUseLotEntryId,
		Long restoreLotEntryId, LocalDateTime restorationAt) {
		return new PointUseCancelRestoration(useCancelOperationId, sourceUseLotEntryId, restoreLotEntryId, null, null,
			restorationAt);
	}

	public static PointUseCancelRestoration expiredOriginalLot(Long useCancelOperationId, Long sourceUseLotEntryId,
		Long restoreLotEntryId, Long expireLotEntryId, Long newLotId, LocalDateTime restorationAt) {
		return new PointUseCancelRestoration(useCancelOperationId, sourceUseLotEntryId, restoreLotEntryId,
			Objects.requireNonNull(expireLotEntryId, "expireLotEntryId must not be null."),
			Objects.requireNonNull(newLotId, "newLotId must not be null."), restorationAt);
	}
}
