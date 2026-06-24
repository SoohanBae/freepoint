package com.soohan530.freepoint.point.infrastructure.repository;

import com.soohan530.freepoint.point.domain.model.PointWallet;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PointWalletRepository extends JpaRepository<PointWallet, Long> {

	Optional<PointWallet> findByUserId(long userId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select wallet from PointWallet wallet where wallet.userId = :userId")
	Optional<PointWallet> findByUserIdForUpdate(@Param("userId") long userId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select wallet from PointWallet wallet where wallet.id = :id")
	Optional<PointWallet> findByIdForUpdate(@Param("id") Long id);

	@Query("""
		select wallet.id
		from PointWallet wallet
		where wallet.nextExpireDate is not null
		  and wallet.nextExpireDate <= :currentDate
		order by wallet.nextExpireDate asc, wallet.id asc
		""")
	List<Long> findDueWalletIds(@Param("currentDate") LocalDate currentDate);
}
