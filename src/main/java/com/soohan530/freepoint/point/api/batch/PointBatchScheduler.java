package com.soohan530.freepoint.point.api.batch;

import com.soohan530.freepoint.point.application.usecase.PointBatchUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "point.batch.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class PointBatchScheduler {

	private static final Logger log = LoggerFactory.getLogger(PointBatchScheduler.class);

	private final PointBatchUseCase pointBatchUseCase;

	public PointBatchScheduler(PointBatchUseCase pointBatchUseCase) {
		this.pointBatchUseCase = pointBatchUseCase;
	}

	@Scheduled(cron = "${point.batch.expire.cron:0 0 0 * * *}")
	public void runExpireBatch() {
		log.info("Point expiration scheduled batch started.");
		pointBatchUseCase.runScheduledExpire();
		log.info("Point expiration scheduled batch finished.");
	}

	@Scheduled(cron = "${point.batch.reconcile.cron:0 0 4 * * *}")
	public void runReconcileBatch() {
		log.info("Point reconciliation scheduled batch started.");
		pointBatchUseCase.runScheduledReconcile();
		log.info("Point reconciliation scheduled batch finished.");
	}
}
