package com.soohan530.freepoint.point.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;

import com.soohan530.freepoint.point.application.command.CancelUseCommand;
import com.soohan530.freepoint.point.application.command.CreateWalletCommand;
import com.soohan530.freepoint.point.application.command.EarnPointCommand;
import com.soohan530.freepoint.point.application.command.UsePointCommand;
import com.soohan530.freepoint.point.domain.model.PointPolicy;
import com.soohan530.freepoint.point.domain.type.EarnType;
import com.soohan530.freepoint.point.domain.type.PolicyKey;
import com.soohan530.freepoint.point.domain.type.RestoreType;
import com.soohan530.freepoint.point.infrastructure.repository.PointIdempotencyRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointLotEntryRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointLotRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointOperationRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointPolicyRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointUseCancelRestorationRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointWalletRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.util.ReflectionTestUtils;

@SpringBootTest
class PointAcceptanceScenarioTest {

	private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
	private static final LocalDateTime TRANSACTION_AT = LocalDateTime.of(2026, 6, 23, 10, 30);
	private static final LocalDate TODAY = LocalDate.of(2026, 6, 23);
	private static final long USER_ID = 999001L;

	@Autowired
	private PointCommandUseCase pointCommandUseCase;

	@Autowired
	private PointBatchUseCase pointBatchUseCase;

	@Autowired
	private PointWalletRepository walletRepository;

	@Autowired
	private PointLotRepository lotRepository;

	@Autowired
	private PointOperationRepository operationRepository;

	@Autowired
	private PointLotEntryRepository lotEntryRepository;

	@Autowired
	private PointIdempotencyRepository idempotencyRepository;

	@Autowired
	private PointUseCancelRestorationRepository restorationRepository;

	@Autowired
	private PointPolicyRepository policyRepository;

	@BeforeEach
	void setUp() {
		restorationRepository.deleteAll();
		idempotencyRepository.deleteAll();
		lotEntryRepository.deleteAll();
		lotRepository.deleteAll();
		operationRepository.deleteAll();
		walletRepository.deleteAll();
		policyRepository.deleteAll();
		seedPolicies();
	}

	@Test
	@DisplayName("과제 예시 시나리오는 배치 만료 후 부분 사용 취소로 최종 잔액과 취소 가능 금액을 맞춘다")
	void assignmentScenarioExpiresByBatchThenPartiallyCancelsUse() {
		// given: A 1,000 + B 500 적립, C 1,200 사용
		pointCommandUseCase.createWallet(new CreateWalletCommand(USER_ID));
		var earnA = pointCommandUseCase.earn(new EarnPointCommand(
			"earn-a",
			USER_ID,
			1_000,
			TODAY.plusDays(1),
			EarnType.EVENT,
			null
		)).result();
		var earnB = pointCommandUseCase.earn(new EarnPointCommand(
			"earn-b",
			USER_ID,
			500,
			TODAY.plusDays(365),
			EarnType.EVENT,
			null
		)).result();
		var use = pointCommandUseCase.use(new UsePointCommand(
			"use-c",
			USER_ID,
			"A1234",
			1_200,
			null
		)).result();

		// then: Step 3 — A 1,000 + B 200 사용 배분
		assertThat(use.availableBalance()).isEqualTo(300);
		assertThat(use.allocations())
			.extracting("earnOperationId", "usedAmount")
			.containsExactly(
				org.assertj.core.groups.Tuple.tuple(earnA.id(), 1_000L),
				org.assertj.core.groups.Tuple.tuple(earnB.id(), 200L)
			);
		assertThat(lotRepository.findByPointOperationId(earnA.id()))
			.hasValueSatisfying(lot -> assertThat(lot.getRemainingAmount()).isZero());
		assertThat(lotRepository.findByPointOperationId(earnB.id()))
			.hasValueSatisfying(lot -> assertThat(lot.getRemainingAmount()).isEqualTo(300));

		// when: Step 4 — A 적립 만료일 도래 후 정기 만료 배치 실행
		var lotA = lotRepository.findByPointOperationId(earnA.id()).orElseThrow();
		ReflectionTestUtils.setField(lotA, "expireDate", TODAY);
		lotRepository.saveAndFlush(lotA);
		var wallet = walletRepository.findByUserId(USER_ID).orElseThrow();
		wallet.refreshNextExpireDate(TODAY);
		walletRepository.saveAndFlush(wallet);
		pointBatchUseCase.runScheduledBatch();

		var cancel = pointCommandUseCase.cancelUse(new CancelUseCommand(
			"cancel-d",
			USER_ID,
			"A1234",
			1_100,
			null
		)).result();

		// then: Step 5 — 1,100 부분 사용 취소 후 lot별 잔액
		assertThat(cancel.availableBalance()).isEqualTo(1_400);
		assertThat(cancel.remainingCancelableAmount()).isEqualTo(100);
		assertThat(cancel.restorations())
			.extracting("originalEarnOperationId", "restoredAmount", "restoreType")
			.containsExactly(
				org.assertj.core.groups.Tuple.tuple(earnA.id(), 1_000L, RestoreType.NEW_EARN_EXPIRED_RESTORE.name()),
				org.assertj.core.groups.Tuple.tuple(earnB.id(), 100L, RestoreType.ORIGINAL_EARN.name())
			);
		assertThat(lotRepository.findByPointOperationId(earnA.id()))
			.hasValueSatisfying(lot -> assertThat(lot.getRemainingAmount()).isZero());
		assertThat(lotRepository.findByPointOperationId(earnB.id()))
			.hasValueSatisfying(lot -> assertThat(lot.getRemainingAmount()).isEqualTo(400));
		assertThat(lotRepository.findAll())
			.filteredOn(lot -> lot.getEarnType() == EarnType.USE_CANCEL_EXPIRED_RESTORE)
			.singleElement()
			.satisfies(lot -> assertThat(lot.getRemainingAmount()).isEqualTo(1_000));
	}

	private void seedPolicies() {
		policyRepository.saveAndFlush(PointPolicy.create(
			PolicyKey.MAX_EARN_AMOUNT_PER_REQUEST,
			100_000,
			TRANSACTION_AT.minusDays(1),
			null,
			"1회 적립 한도"
		));
		policyRepository.saveAndFlush(PointPolicy.create(
			PolicyKey.MAX_BALANCE_PER_USER,
			200_000,
			TRANSACTION_AT.minusDays(1),
			null,
			"회원 보유 한도"
		));
		policyRepository.saveAndFlush(PointPolicy.create(
			PolicyKey.USE_CANCEL_EXPIRED_RESTORE_DAYS,
			7,
			TRANSACTION_AT.minusDays(1),
			null,
			"만료 포인트 사용 취소 보상 적립 유효일"
		));
	}

	@TestConfiguration
	static class FixedClockConfiguration {

		@Bean
		@Primary
		Clock fixedPointClock() {
			return Clock.fixed(TRANSACTION_AT.atZone(ZONE).toInstant(), ZONE);
		}
	}
}
