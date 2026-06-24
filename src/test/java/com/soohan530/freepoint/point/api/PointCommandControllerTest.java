package com.soohan530.freepoint.point.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.soohan530.freepoint.point.application.exception.PointApplicationException;
import com.soohan530.freepoint.point.application.exception.PointErrorCode;
import com.soohan530.freepoint.point.application.result.CommandOutcome;
import com.soohan530.freepoint.point.application.result.CancelEarnResult;
import com.soohan530.freepoint.point.application.result.CancelUseResult;
import com.soohan530.freepoint.point.application.result.CommandOutcome;
import com.soohan530.freepoint.point.application.result.CreateWalletResult;
import com.soohan530.freepoint.point.application.result.CommandOutcome;
import com.soohan530.freepoint.point.application.result.EarnPointResult;
import com.soohan530.freepoint.point.application.result.UsePointResult;
import com.soohan530.freepoint.point.application.usecase.PointCommandUseCase;
import com.soohan530.freepoint.point.domain.type.EarnType;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(PointCommandController.class)
@Import(PointExceptionHandler.class)
class PointCommandControllerTest {

	private static final LocalDateTime TRANSACTION_AT = LocalDateTime.of(2026, 6, 21, 21, 0);
	private static final LocalDate EXPIRE_DATE = LocalDate.of(2027, 6, 21);

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private PointCommandUseCase pointCommandUseCase;

	@Test
	@DisplayName("신규 지갑 생성은 201과 created true 응답을 반환한다")
	void createWalletReturnsCreated() throws Exception {
		when(pointCommandUseCase.createWallet(any()))
			.thenReturn(new CreateWalletResult(101L, 10001L, 0L, null, true));

		mockMvc.perform(post("/api/v1/users/10001/points/wallet")
				.contentType(MediaType.APPLICATION_JSON))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.data.walletId").value(101))
			.andExpect(jsonPath("$.data.userId").value(10001))
			.andExpect(jsonPath("$.data.availableBalance").value(0))
			.andExpect(jsonPath("$.data.nextExpireDate").isEmpty())
			.andExpect(jsonPath("$.data.created").value(true))
			.andExpect(jsonPath("$.requestedAt").exists());
	}

	@Test
	@DisplayName("기존 지갑 재호출은 200과 created false 응답을 반환한다")
	void createWalletReturnsOkWhenAlreadyExists() throws Exception {
		when(pointCommandUseCase.createWallet(any()))
			.thenReturn(new CreateWalletResult(101L, 10001L, 500L, EXPIRE_DATE, false));

		mockMvc.perform(post("/api/v1/users/10001/points/wallet")
				.contentType(MediaType.APPLICATION_JSON))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.created").value(false))
			.andExpect(jsonPath("$.data.availableBalance").value(500))
			.andExpect(jsonPath("$.data.nextExpireDate").value("2027-06-21"));
	}

	@Test
	@DisplayName("일반 적립 성공 시 201과 계약 JSON 필드를 반환한다")
	void earnReturnsCreatedWithContractFields() throws Exception {
		when(pointCommandUseCase.earn(any()))
			.thenReturn(CommandOutcome.created(new EarnPointResult(
				1L, 10L, 10001L, 1000L, EarnType.EVENT, 1000L, EXPIRE_DATE, TRANSACTION_AT)));

		mockMvc.perform(post("/api/v1/points/earn")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{
					  "requestId": "earn-20260621-001",
					  "userId": 10001,
					  "amount": 1000,
					  "expireDate": "2027-06-21",
					  "earnType": "EVENT"
					}
					"""))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.data.operationId").value(1))
			.andExpect(jsonPath("$.data.lotId").value(10))
			.andExpect(jsonPath("$.data.userId").value(10001))
			.andExpect(jsonPath("$.data.amount").value(1000))
			.andExpect(jsonPath("$.data.earnType").value("EVENT"))
			.andExpect(jsonPath("$.data.availableBalance").value(1000))
			.andExpect(jsonPath("$.data.expireDate").value("2027-06-21"))
			.andExpect(jsonPath("$.data.transactionAt").value("2026-06-21T21:00:00"))
			.andExpect(jsonPath("$.requestedAt").exists());
	}

	@Test
	@DisplayName("적립 요청 금액이 0 이하면 400과 필드 오류를 반환한다")
	void earnRejectsNonPositiveAmount() throws Exception {
		mockMvc.perform(post("/api/v1/points/earn")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{
					  "requestId": "earn-20260621-001",
					  "userId": 10001,
					  "amount": 0,
					  "earnType": "EVENT"
					}
					"""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("INVALID_POINT_AMOUNT"))
			.andExpect(jsonPath("$.error.message").value("요청 값이 올바르지 않습니다."))
			.andExpect(jsonPath("$.error.details.fields[0].field").value("amount"))
			.andExpect(jsonPath("$.requestedAt").exists());
	}

	@Test
	@DisplayName("적립 취소 성공 시 201과 취소 결과 필드를 반환한다")
	void cancelEarnReturnsCreatedWithContractFields() throws Exception {
		when(pointCommandUseCase.cancelEarn(any()))
			.thenReturn(CommandOutcome.created(new CancelEarnResult(
				2L, 1L, 300L, 300L, 700L, 700L, TRANSACTION_AT)));

		mockMvc.perform(post("/api/v1/points/earn/cancel")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{
					  "requestId": "earn-cancel-001",
					  "userId": 10001,
					  "earnOperationId": 1,
					  "amount": 300
					}
					"""))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.data.cancelOperationId").value(2))
			.andExpect(jsonPath("$.data.originalEarnOperationId").value(1))
			.andExpect(jsonPath("$.data.cancelAmount").value(300))
			.andExpect(jsonPath("$.data.cumulativeCancelledAmount").value(300))
			.andExpect(jsonPath("$.data.remainingCancelableAmount").value(700))
			.andExpect(jsonPath("$.data.availableBalance").value(700))
			.andExpect(jsonPath("$.data.transactionAt").value("2026-06-21T21:00:00"));
	}

	@Test
	@DisplayName("주문 사용 성공 시 201과 배분 결과를 반환한다")
	void useReturnsCreatedWithAllocations() throws Exception {
		when(pointCommandUseCase.use(any()))
			.thenReturn(CommandOutcome.created(new UsePointResult(
				3L,
				"A1234",
				1200L,
				1200L,
				List.of(new UsePointResult.AllocationResult(21L, 3L, 11L, 1000L, LocalDate.of(2026, 6, 11), false)),
				300L,
				TRANSACTION_AT
			)));

		mockMvc.perform(post("/api/v1/points/use")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{
					  "requestId": "use-order-A1234-001",
					  "userId": 10001,
					  "orderId": "A1234",
					  "amount": 1200
					}
					"""))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.data.operationId").value(3))
			.andExpect(jsonPath("$.data.orderId").value("A1234"))
			.andExpect(jsonPath("$.data.usedAmount").value(1200))
			.andExpect(jsonPath("$.data.cancelableAmount").value(1200))
			.andExpect(jsonPath("$.data.allocations[0].lotEntryId").value(21))
			.andExpect(jsonPath("$.data.allocations[0].operationId").value(3))
			.andExpect(jsonPath("$.data.allocations[0].earnOperationId").value(11))
			.andExpect(jsonPath("$.data.allocations[0].usedAmount").value(1000))
			.andExpect(jsonPath("$.data.allocations[0].expireDate").value("2026-06-11"))
			.andExpect(jsonPath("$.data.allocations[0].manual").value(false))
			.andExpect(jsonPath("$.data.availableBalance").value(300));
	}

	@Test
	@DisplayName("이미 사용된 orderId면 409와 POINT_ORDER_ALREADY_USED를 반환한다")
	void useReturnsOrderAlreadyUsed() throws Exception {
		when(pointCommandUseCase.use(any()))
			.thenThrow(new PointApplicationException(
				PointErrorCode.POINT_ORDER_ALREADY_USED, "이미 포인트 사용 처리된 주문입니다."));

		mockMvc.perform(post("/api/v1/points/use")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{
					  "requestId": "use-order-A1234-002",
					  "userId": 10001,
					  "orderId": "A1234",
					  "amount": 1200
					}
					"""))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("POINT_ORDER_ALREADY_USED"));
	}

	@Test
	@DisplayName("사용 취소 성공 시 201과 복원 결과를 반환한다")
	void cancelUseReturnsCreatedWithRestorations() throws Exception {
		when(pointCommandUseCase.cancelUse(any()))
			.thenReturn(CommandOutcome.created(new CancelUseResult(
				4L,
				3L,
				1100L,
				1100L,
				1100L,
				100L,
				1400L,
				TRANSACTION_AT,
				List.of(new CancelUseResult.RestorationResult(
					12L, "ORIGINAL_EARN", 100L, null, null, null))
			)));

		mockMvc.perform(post("/api/v1/points/use/cancel")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{
					  "requestId": "use-cancel-001",
					  "userId": 10001,
					  "orderId": "A1234",
					  "amount": 1100
					}
					"""))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.data.cancelOperationId").value(4))
			.andExpect(jsonPath("$.data.originalUseOperationId").value(3))
			.andExpect(jsonPath("$.data.cancelAmount").value(1100))
			.andExpect(jsonPath("$.data.restoredAmount").value(1100))
			.andExpect(jsonPath("$.data.restorations[0].restoreType").value("ORIGINAL_EARN"))
			.andExpect(jsonPath("$.data.restorations[0].restoredAmount").value(100))
			.andExpect(jsonPath("$.data.availableBalance").value(1400));
	}
}
