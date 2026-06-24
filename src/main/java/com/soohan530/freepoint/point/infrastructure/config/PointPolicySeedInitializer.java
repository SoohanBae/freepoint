package com.soohan530.freepoint.point.infrastructure.config;

import com.soohan530.freepoint.point.domain.model.PointPolicy;
import com.soohan530.freepoint.point.domain.type.PolicyKey;
import com.soohan530.freepoint.point.infrastructure.repository.PointPolicyRepository;
import java.time.LocalDateTime;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
public class PointPolicySeedInitializer implements ApplicationRunner {

	private static final LocalDateTime EFFECTIVE_FROM = LocalDateTime.of(2026, 1, 1, 0, 0);
	private static final LocalDateTime EFFECTIVE_TO = LocalDateTime.of(2027, 1, 1, 0, 0);

	private final PointPolicyRepository pointPolicyRepository;

	public PointPolicySeedInitializer(PointPolicyRepository pointPolicyRepository) {
		this.pointPolicyRepository = pointPolicyRepository;
	}

	@Override
	public void run(ApplicationArguments args) {
		if (pointPolicyRepository.count() > 0) {
			return;
		}
		pointPolicyRepository.save(PointPolicy.create(
			PolicyKey.MAX_EARN_AMOUNT_PER_REQUEST,
			100_000L,
			EFFECTIVE_FROM,
			EFFECTIVE_TO,
			"1회 적립 한도"
		));
		pointPolicyRepository.save(PointPolicy.create(
			PolicyKey.MAX_BALANCE_PER_USER,
			200_000L,
			EFFECTIVE_FROM,
			EFFECTIVE_TO,
			"회원 보유 한도"
		));
		pointPolicyRepository.save(PointPolicy.create(
			PolicyKey.USE_CANCEL_EXPIRED_RESTORE_DAYS,
			7L,
			EFFECTIVE_FROM,
			EFFECTIVE_TO,
			"만료 포인트 사용 취소 보상 적립 유효일"
		));
	}
}
