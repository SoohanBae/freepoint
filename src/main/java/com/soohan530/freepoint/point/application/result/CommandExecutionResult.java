package com.soohan530.freepoint.point.application.result;

public record CommandExecutionResult<T>(T result, Long operationId) {
}
