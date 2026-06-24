package com.soohan530.freepoint.point.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.soohan530.freepoint.point.domain.type.EarnType;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PointWalletTest {

	@Test
	@DisplayName("지갑 잔액은 음수가 될 수 없다")
	void walletBalanceCannotBeNegative() {
		// given
		var wallet = PointWallet.create(1L);
		wallet.increase(1_000, LocalDate.of(2026, 12, 1));

		// when & then
		assertThatThrownBy(() -> wallet.decrease(1_001))
			.isInstanceOf(IllegalStateException.class);
		assertThat(wallet.getAvailableBalance()).isEqualTo(1_000);
	}

	@Test
	@DisplayName("지갑 다음 만료일은 가장 빠른 가용 lot 만료일로 유지한다")
	void walletKeepsEarliestNextExpireDate() {
		// given
		var wallet = PointWallet.create(1L);

		// when
		wallet.increase(1_000, LocalDate.of(2026, 12, 10));
		wallet.increase(500, LocalDate.of(2026, 12, 5));
		wallet.increase(300, LocalDate.of(2026, 12, 20));

		// then
		assertThat(wallet.getAvailableBalance()).isEqualTo(1_800);
		assertThat(wallet.getNextExpireDate()).isEqualTo(LocalDate.of(2026, 12, 5));
	}

	@Test
	@DisplayName("lot 잔여액은 음수가 될 수 없다")
	void lotRemainingAmountCannotBeNegative() {
		// given
		var lot = earnLot(1_000);

		// when & then
		assertThatThrownBy(() -> lot.use(1_001))
			.isInstanceOf(IllegalStateException.class);
		assertThat(lot.getRemainingAmount()).isEqualTo(1_000);
	}

	@Test
	@DisplayName("lot 복원 잔여액은 원 적립액을 초과할 수 없다")
	void lotRestoredAmountCannotExceedOriginalAmount() {
		// given
		var lot = earnLot(1_000);
		lot.use(400);

		// when & then
		assertThatThrownBy(() -> lot.restore(401))
			.isInstanceOf(IllegalStateException.class);
		assertThat(lot.getRemainingAmount()).isEqualTo(600);
	}

	@Test
	@DisplayName("lot 만료는 남은 잔액을 0으로 만든다")
	void lotExpirationClearsRemainingAmount() {
		// given
		var lot = earnLot(1_000);
		lot.use(400);

		// when
		lot.expireRemaining();

		// then
		assertThat(lot.getRemainingAmount()).isZero();
	}

	private PointLot earnLot(long amount) {
		return PointLot.create(
			1L,
			1L,
			amount,
			EarnType.PURCHASE_REWARD,
			LocalDate.of(2026, 12, 1),
			LocalDateTime.of(2026, 6, 23, 10, 0)
		);
	}
}
