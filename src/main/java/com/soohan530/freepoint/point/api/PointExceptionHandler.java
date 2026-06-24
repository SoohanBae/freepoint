package com.soohan530.freepoint.point.api;

import com.soohan530.freepoint.point.api.dto.ErrorResponse;
import com.soohan530.freepoint.point.application.exception.PointApplicationException;
import com.soohan530.freepoint.point.application.exception.PointErrorCode;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class PointExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(PointExceptionHandler.class);

	private static final Map<PointErrorCode, HttpStatus> STATUS_MAP = Map.ofEntries(
		Map.entry(PointErrorCode.INVALID_POINT_AMOUNT, HttpStatus.BAD_REQUEST),
		Map.entry(PointErrorCode.INVALID_EXPIRE_DATE, HttpStatus.BAD_REQUEST),
		Map.entry(PointErrorCode.INVALID_EARN_TYPE, HttpStatus.BAD_REQUEST),
		Map.entry(PointErrorCode.POINT_POLICY_VIOLATION, HttpStatus.BAD_REQUEST),
		Map.entry(PointErrorCode.POINT_BALANCE_NOT_ENOUGH, HttpStatus.BAD_REQUEST),
		Map.entry(PointErrorCode.POINT_EARN_ALREADY_USED, HttpStatus.BAD_REQUEST),
		Map.entry(PointErrorCode.POINT_EARN_EXPIRED, HttpStatus.BAD_REQUEST),
		Map.entry(PointErrorCode.POINT_CANCEL_AMOUNT_EXCEEDED, HttpStatus.BAD_REQUEST),
		Map.entry(PointErrorCode.POINT_OPERATION_NOT_FOUND, HttpStatus.NOT_FOUND),
		Map.entry(PointErrorCode.MISSING_REQUEST_ID, HttpStatus.BAD_REQUEST),
		Map.entry(PointErrorCode.REQUEST_ID_ALREADY_USED, HttpStatus.CONFLICT),
		Map.entry(PointErrorCode.POINT_ORDER_ALREADY_USED, HttpStatus.CONFLICT),
		Map.entry(PointErrorCode.POINT_WALLET_NOT_READY, HttpStatus.SERVICE_UNAVAILABLE),
		Map.entry(PointErrorCode.POINT_POLICY_CONFIGURATION_INVALID, HttpStatus.INTERNAL_SERVER_ERROR)
	);

	@ExceptionHandler(PointApplicationException.class)
	public ResponseEntity<ErrorResponse> handlePointApplication(PointApplicationException exception) {
		var status = STATUS_MAP.getOrDefault(exception.getErrorCode(), HttpStatus.INTERNAL_SERVER_ERROR);
		var body = exception.getDetails() != null
			? ErrorResponse.withDetails(exception.getErrorCode().name(), exception.getMessage(), exception.getDetails())
			: ErrorResponse.of(exception.getErrorCode().name(), exception.getMessage());
		return ResponseEntity.status(status).body(body);
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException exception) {
		var fields = exception.getBindingResult().getFieldErrors().stream()
			.map(error -> new ErrorResponse.FieldError(error.getField(), error.getDefaultMessage()))
			.toList();
		var body = ErrorResponse.withFields("INVALID_POINT_AMOUNT", "요청 값이 올바르지 않습니다.", fields);
		return ResponseEntity.badRequest().body(body);
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<ErrorResponse> handleUnreadable(HttpMessageNotReadableException exception) {
		var body = ErrorResponse.of("INVALID_POINT_AMOUNT", "요청 본문을 읽을 수 없습니다.");
		return ResponseEntity.badRequest().body(body);
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<ErrorResponse> handleUnexpected(Exception exception) {
		log.error("Unhandled exception", exception);
		var body = ErrorResponse.of("INTERNAL_SERVER_ERROR", "내부 서버 오류가 발생했습니다.");
		return ResponseEntity.internalServerError().body(body);
	}
}
