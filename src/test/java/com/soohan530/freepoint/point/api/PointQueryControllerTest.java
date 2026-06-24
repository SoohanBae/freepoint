package com.soohan530.freepoint.point.api;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.soohan530.freepoint.point.application.result.BalanceResult;
import com.soohan530.freepoint.point.application.usecase.PointQueryUseCase;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(PointQueryController.class)
@Import(PointExceptionHandler.class)
class PointQueryControllerTest {

	private static final LocalDate EXPIRE_DATE = LocalDate.of(2026, 6, 30);

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private PointQueryUseCase pointQueryUseCase;

	@Test
	@DisplayName("잔액 조회는 200과 계약 JSON 필드를 반환한다")
	void balanceReturnsOkWithContractFields() throws Exception {
		when(pointQueryUseCase.getBalance(anyLong()))
			.thenReturn(new BalanceResult(10001L, 6400L, EXPIRE_DATE, 5000L));

		mockMvc.perform(get("/api/v1/users/10001/points/balance"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.userId").value(10001))
			.andExpect(jsonPath("$.data.availableBalance").value(6400))
			.andExpect(jsonPath("$.data.expireWithin30DaysAmount").value(5000))
			.andExpect(jsonPath("$.data.nextExpireDate").value("2026-06-30"))
			.andExpect(jsonPath("$.requestedAt").exists());
	}
}
