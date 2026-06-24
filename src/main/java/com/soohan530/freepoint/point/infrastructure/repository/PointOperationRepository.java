package com.soohan530.freepoint.point.infrastructure.repository;

import com.soohan530.freepoint.point.domain.model.PointOperation;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PointOperationRepository extends JpaRepository<PointOperation, Long> {

	Optional<PointOperation> findByOrderId(String orderId);

	@Query("""
		select count(operation.id)
		from PointOperation operation
		where operation.walletId = :walletId
		  and operation.transactionType = com.soohan530.freepoint.point.domain.type.TransactionType.USE
		  and operation.amount <> (
		    select coalesce(sum(entry.amount), 0)
		    from PointLotEntry entry
		    where entry.pointOperationId = operation.id
		      and entry.transactionType = com.soohan530.freepoint.point.domain.type.TransactionType.USE
		  )
		""")
	long countUseOperationAmountMismatches(@Param("walletId") Long walletId);

	@Query("""
		select count(operation.id)
		from PointOperation operation
		where operation.walletId = :walletId
		  and operation.transactionType = com.soohan530.freepoint.point.domain.type.TransactionType.USE_CANCEL
		  and operation.amount <> (
		    select coalesce(sum(restoreEntry.amount), 0)
		    from PointUseCancelRestoration restoration
		      join PointLotEntry restoreEntry on restoreEntry.id = restoration.restoreLotEntryId
		    where restoration.useCancelOperationId = operation.id
		  )
		""")
	long countUseCancelOperationAmountMismatches(@Param("walletId") Long walletId);
}
