package com.soohan530.freepoint.point.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.soohan530.freepoint.point.application.result.CommandOutcome;
import com.soohan530.freepoint.point.application.result.EarnPointResult;
import com.soohan530.freepoint.point.application.usecase.PointCommandUseCase;
import com.soohan530.freepoint.point.domain.type.EarnType;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(AdminPointCommandController.class)
@Import(PointExceptionHandler.class)
class AdminPointCommandControllerTest {

	private static final LocalDateTime TRANSACTION_AT = LocalDateTime.of(2026, 6, 21, 21, 46);
	private static final LocalDate EXPIRE_DATE = LocalDate.of(2026, 6, 30);

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private PointCommandUseCase pointCommandUseCase;

	@Test
	@DisplayName("관리자 수기 지급 성공 시 201과 MANUAL 적립 결과를 반환한다")
	void manualEarnReturnsCreatedWithContractFields() throws Exception {
		when(pointCommandUseCase.manualEarn(any()))
			.thenReturn(CommandOutcome.created(new EarnPointResult(
				6L, 16L, 10001L, 5000L, EarnType.MANUAL, 6400L, EXPIRE_DATE, TRANSACTION_AT)));

		mockMvc.perform(post("/api/v1/admin/users/10001/points/manual-earns")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{
					  "requestId": "manual-earn-001",
					  "amount": 5000,
					  "expireDate": "2026-06-30",
					  "internalMemo": "고객 보상 지급"
					}
					"""))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.data.operationId").value(6))
			.andExpect(jsonPath("$.data.lotId").value(16))
			.andExpect(jsonPath("$.data.userId").value(10001))
			.andExpect(jsonPath("$.data.amount").value(5000))
			.andExpect(jsonPath("$.data.earnType").value("MANUAL"))
			.andExpect(jsonPath("$.data.availableBalance").value(6400))
			.andExpect(jsonPath("$.data.expireDate").value("2026-06-30"))
			.andExpect(jsonPath("$.data.transactionAt").value("2026-06-21T21:46:00"))
			.andExpect(jsonPath("$.requestedAt").exists());
	}

	@Test
	@DisplayName("관리자 수기 지급 요청 금액이 0 이하면 400과 필드 오류를 반환한다")
	void manualEarnRejectsNonPositiveAmount() throws Exception {
		mockMvc.perform(post("/api/v1/admin/users/10001/points/manual-earns")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
					{
					  "requestId": "manual-earn-001",
					  "amount": 0
					}
					"""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("INVALID_POINT_AMOUNT"))
			.andExpect(jsonPath("$.error.details.fields[0].field").value("amount"));
	}
}
