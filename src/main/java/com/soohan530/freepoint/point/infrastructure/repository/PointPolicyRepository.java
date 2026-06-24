package com.soohan530.freepoint.point.infrastructure.repository;

import com.soohan530.freepoint.point.domain.model.PointPolicy;
import com.soohan530.freepoint.point.domain.type.PolicyKey;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PointPolicyRepository extends JpaRepository<PointPolicy, Long> {

	@Query("""
		select policy
		from PointPolicy policy
		where policy.policyKey = :policyKey
		  and policy.effectiveFrom <= :at
		  and (policy.effectiveTo is null or :at < policy.effectiveTo)
		""")
	List<PointPolicy> findEffectivePolicies(@Param("policyKey") PolicyKey policyKey, @Param("at") LocalDateTime at);
}
