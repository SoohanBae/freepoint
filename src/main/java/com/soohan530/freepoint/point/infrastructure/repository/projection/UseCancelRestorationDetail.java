package com.soohan530.freepoint.point.infrastructure.repository.projection;

import java.time.LocalDate;

public interface UseCancelRestorationDetail {

	Long getSourceEarnOperationId();

	Long getSourceUseOperationId();

	String getRestoreType();

	long getRestoredAmount();

	Long getExpireOperationId();

	Long getNewEarnOperationId();

	LocalDate getNewExpireDate();
}
