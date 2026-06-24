package com.soohan530.freepoint.point.infrastructure.repository;

import com.soohan530.freepoint.point.domain.model.PointLotEntry;
import com.soohan530.freepoint.point.domain.type.TransactionType;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PointLotEntryRepository extends JpaRepository<PointLotEntry, Long> {

	boolean existsByPointLotIdAndTransactionType(Long pointLotId, TransactionType transactionType);

	List<PointLotEntry> findByPointOperationIdAndTransactionTypeOrderByIdAsc(
		Long pointOperationId,
		TransactionType transactionType
	);

	List<PointLotEntry> findByPointOperationIdAndTransactionTypeOrderByIdDesc(
		Long pointOperationId,
		TransactionType transactionType
	);

}
