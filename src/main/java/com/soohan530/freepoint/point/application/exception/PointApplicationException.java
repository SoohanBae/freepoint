package com.soohan530.freepoint.point.application.exception;

import java.util.Map;
import lombok.Getter;

@Getter
public class PointApplicationException extends RuntimeException {

	private final PointErrorCode errorCode;
	private final Map<String, Object> details;

	public PointApplicationException(PointErrorCode errorCode, String message) {
		this(errorCode, message, null);
	}

	public PointApplicationException(PointErrorCode errorCode, String message, Map<String, Object> details) {
		super(message);
		this.errorCode = errorCode;
		this.details = details;
	}

	public static PointApplicationException missingRequestId() {
		return new PointApplicationException(PointErrorCode.MISSING_REQUEST_ID, "requestId는 필수입니다.");
	}
}
