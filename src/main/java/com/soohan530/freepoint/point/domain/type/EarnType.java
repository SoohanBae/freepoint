package com.soohan530.freepoint.point.domain.type;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "적립 유형")
public enum EarnType {
	PURCHASE_REWARD,
	REVIEW_REWARD,
	EVENT,
	MANUAL,
	USE_CANCEL_EXPIRED_RESTORE
}
