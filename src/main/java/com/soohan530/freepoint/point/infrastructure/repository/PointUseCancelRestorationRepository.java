package com.soohan530.freepoint.point.infrastructure.repository;

import com.soohan530.freepoint.point.domain.model.PointUseCancelRestoration;
import com.soohan530.freepoint.point.infrastructure.repository.projection.RestoredAmountBySourceUseLotEntryId;
import com.soohan530.freepoint.point.infrastructure.repository.projection.UseCancelRestorationDetail;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PointUseCancelRestorationRepository extends JpaRepository<PointUseCancelRestoration, Long> {

	List<PointUseCancelRestoration> findByUseCancelOperationIdOrderByIdAsc(Long useCancelOperationId);

	@Query("""
		select coalesce(sum(restoreEntry.amount), 0)
		from PointUseCancelRestoration restoration
		  join PointLotEntry restoreEntry on restoreEntry.id = restoration.restoreLotEntryId
		where restoration.sourceUseLotEntryId = :sourceUseLotEntryId
		""")
	long sumRestoredAmountBySourceUseLotEntryId(@Param("sourceUseLotEntryId") Long sourceUseLotEntryId);

	@Query("""
		select restoration.sourceUseLotEntryId as sourceUseLotEntryId,
		       coalesce(sum(restoreEntry.amount), 0) as restoredAmount
		from PointUseCancelRestoration restoration
		  join PointLotEntry restoreEntry on restoreEntry.id = restoration.restoreLotEntryId
		where restoration.sourceUseLotEntryId in :sourceUseLotEntryIds
		group by restoration.sourceUseLotEntryId
		""")
	List<RestoredAmountBySourceUseLotEntryId> querySumRestoredAmountsBySourceUseLotEntryIds(
		@Param("sourceUseLotEntryIds") List<Long> sourceUseLotEntryIds
	);

	default Map<Long, Long> sumRestoredAmountsBySourceUseLotEntryIds(List<Long> sourceUseLotEntryIds) {
		if (sourceUseLotEntryIds == null || sourceUseLotEntryIds.isEmpty()) {
			return Map.of();
		}
		return querySumRestoredAmountsBySourceUseLotEntryIds(sourceUseLotEntryIds).stream()
			.collect(Collectors.toMap(
				RestoredAmountBySourceUseLotEntryId::getSourceUseLotEntryId,
				RestoredAmountBySourceUseLotEntryId::getRestoredAmount
			));
	}

	@Query("""
		select coalesce(sum(restoreEntry.amount), 0)
		from PointUseCancelRestoration restoration
		  join PointLotEntry restoreEntry on restoreEntry.id = restoration.restoreLotEntryId
		  join PointLotEntry sourceEntry on sourceEntry.id = restoration.sourceUseLotEntryId
		where sourceEntry.pointOperationId = :useOperationId
		""")
	long sumRestoredAmountByUseOperationId(@Param("useOperationId") Long useOperationId);

	@Query("""
		select restoration
		from PointUseCancelRestoration restoration
		  join PointLotEntry restoreEntry on restoreEntry.id = restoration.restoreLotEntryId
		where restoration.useCancelOperationId = :useCancelOperationId
		order by restoreEntry.id asc
		""")
	List<PointUseCancelRestoration> findByUseCancelOperationIdOrderByRestoreEntryIdAsc(
		@Param("useCancelOperationId") Long useCancelOperationId
	);

	@Query("""
		select sourceLot.pointOperationId as sourceEarnOperationId,
		       sourceEntry.pointOperationId as sourceUseOperationId,
		       case when restoration.newLotId is null then 'ORIGINAL_EARN' else 'NEW_EARN_EXPIRED_RESTORE' end as restoreType,
		       restoreEntry.amount as restoredAmount,
		       expireEntry.pointOperationId as expireOperationId,
		       newLot.pointOperationId as newEarnOperationId,
		       newLot.expireDate as newExpireDate
		from PointUseCancelRestoration restoration
		  join PointLotEntry sourceEntry on sourceEntry.id = restoration.sourceUseLotEntryId
		  join PointLot sourceLot on sourceLot.id = sourceEntry.pointLotId
		  join PointLotEntry restoreEntry on restoreEntry.id = restoration.restoreLotEntryId
		  left join PointLotEntry expireEntry on expireEntry.id = restoration.expireLotEntryId
		  left join PointLot newLot on newLot.id = restoration.newLotId
		where restoration.useCancelOperationId = :useCancelOperationId
		order by restoreEntry.id asc
		""")
	List<UseCancelRestorationDetail> findRestorationDetailsByUseCancelOperationId(
		@Param("useCancelOperationId") Long useCancelOperationId
	);
}
