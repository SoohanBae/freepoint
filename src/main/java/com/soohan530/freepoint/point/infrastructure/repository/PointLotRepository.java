package com.soohan530.freepoint.point.infrastructure.repository;

import com.soohan530.freepoint.point.domain.model.PointLot;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PointLotRepository extends JpaRepository<PointLot, Long> {

	Optional<PointLot> findByPointOperationId(Long pointOperationId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
		select lot
		from PointLot lot
		where lot.pointOperationId = :pointOperationId
		""")
	Optional<PointLot> findByPointOperationIdForUpdate(@Param("pointOperationId") Long pointOperationId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
		select lot
		from PointLot lot
		where lot.id in :ids
		order by lot.id asc
		""")
	List<PointLot> findAllByIdInForUpdate(@Param("ids") List<Long> ids);

	@Query("""
		select lot
		from PointLot lot
		where lot.walletId = :walletId
		  and lot.remainingAmount > 0
		  and :currentDate < lot.expireDate
		order by
		  case when lot.earnType = com.soohan530.freepoint.point.domain.type.EarnType.MANUAL then 0 else 1 end,
		  lot.expireDate asc,
		  lot.earnAt asc,
		  lot.id asc
		""")
	List<PointLot> findUsableLots(@Param("walletId") Long walletId, @Param("currentDate") LocalDate currentDate);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
		select lot
		from PointLot lot
		where lot.walletId = :walletId
		  and lot.remainingAmount > 0
		  and lot.expireDate <= :currentDate
		order by lot.expireDate asc, lot.id asc
		""")
	List<PointLot> findDueLotsForUpdate(@Param("walletId") Long walletId, @Param("currentDate") LocalDate currentDate);

	@Query("""
		select min(lot.expireDate)
		from PointLot lot
		where lot.walletId = :walletId
		  and lot.remainingAmount > 0
		  and :currentDate < lot.expireDate
		""")
	Optional<LocalDate> findNextUsableExpireDate(@Param("walletId") Long walletId,
		@Param("currentDate") LocalDate currentDate);

	@Query("""
		select coalesce(sum(lot.remainingAmount), 0)
		from PointLot lot
		where lot.walletId = :walletId
		  and lot.remainingAmount > 0
		  and :currentDate < lot.expireDate
		  and lot.expireDate <= :untilDate
		""")
	long sumExpiringAmountUntil(
		@Param("walletId") Long walletId,
		@Param("currentDate") LocalDate currentDate,
		@Param("untilDate") LocalDate untilDate
	);

	@Query("""
		select coalesce(sum(lot.remainingAmount), 0)
		from PointLot lot
		where lot.walletId = :walletId
		  and :currentDate < lot.expireDate
		""")
	long sumUsableRemainingAmount(@Param("walletId") Long walletId, @Param("currentDate") LocalDate currentDate);

	@Query("""
		select count(lot.id)
		from PointLot lot
		where lot.walletId = :walletId
		  and lot.remainingAmount <> (
		    select coalesce(sum(entry.amount), 0)
		    from PointLotEntry entry
		    where entry.pointLotId = lot.id
		  )
		""")
	long countLotEntryAmountMismatches(@Param("walletId") Long walletId);
}
