package com.soohan530.freepoint.point.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;

import com.soohan530.freepoint.point.application.command.CreateWalletCommand;
import com.soohan530.freepoint.point.infrastructure.repository.PointIdempotencyRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointLotEntryRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointLotRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointOperationRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointUseCancelRestorationRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointWalletRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class PointCommandUseCaseCreateWalletTest {

	@Autowired
	private PointCommandUseCase pointCommandUseCase;

	@Autowired
	private PointWalletRepository walletRepository;

	@Autowired
	private PointOperationRepository operationRepository;

	@Autowired
	private PointLotRepository lotRepository;

	@Autowired
	private PointLotEntryRepository lotEntryRepository;

	@Autowired
	private PointIdempotencyRepository idempotencyRepository;

	@Autowired
	private PointUseCancelRestorationRepository restorationRepository;

	@BeforeEach
	void setUp() {
		restorationRepository.deleteAll();
		idempotencyRepository.deleteAll();
		lotEntryRepository.deleteAll();
		lotRepository.deleteAll();
		operationRepository.deleteAll();
		walletRepository.deleteAll();
	}

	@Test
	@DisplayName("CreateWallet은 신규 회원에 대해 초기 지갑을 생성한다")
	void createWalletCreatesInitialWalletForNewUser() {
		// given
		var command = new CreateWalletCommand(900015L);

		// when
		var result = pointCommandUseCase.createWallet(command);

		// then
		assertThat(result.created()).isTrue();
		assertThat(result.userId()).isEqualTo(900015L);
		assertThat(result.availableBalance()).isZero();
		assertThat(result.nextExpireDate()).isNull();
		assertThat(result.walletId()).isNotNull();
		assertThat(walletRepository.findByUserId(900015L)).hasValueSatisfying(wallet -> {
			assertThat(wallet.getId()).isEqualTo(result.walletId());
			assertThat(wallet.getAvailableBalance()).isZero();
			assertThat(wallet.getNextExpireDate()).isNull();
		});
		assertThat(walletRepository.count()).isEqualTo(1);
		assertNoPointLedgersWereCreated();
	}

	@Test
	@DisplayName("CreateWallet은 같은 userId 재호출 시 지갑을 하나만 유지한다")
	void createWalletIsIdempotentForSameUserId() {
		// given
		var command = new CreateWalletCommand(900014L);

		// when
		var first = pointCommandUseCase.createWallet(command);
		var second = pointCommandUseCase.createWallet(command);

		// then
		assertThat(first.created()).isTrue();
		assertThat(second.created()).isFalse();
		assertThat(second.walletId()).isEqualTo(first.walletId());
		assertThat(walletRepository.findByUserId(900014L)).hasValueSatisfying(wallet -> {
			assertThat(wallet.getAvailableBalance()).isZero();
			assertThat(wallet.getNextExpireDate()).isNull();
		});
		assertThat(walletRepository.count()).isEqualTo(1);
		assertNoPointLedgersWereCreated();
	}

	private void assertNoPointLedgersWereCreated() {
		assertThat(operationRepository.count()).isZero();
		assertThat(lotRepository.count()).isZero();
		assertThat(lotEntryRepository.count()).isZero();
		assertThat(idempotencyRepository.count()).isZero();
		assertThat(restorationRepository.count()).isZero();
	}
}
