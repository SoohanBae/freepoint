package com.soohan530.freepoint.point.application.result;

public record BatchExecutionResult(
	long processedCount,
	long failedCount
) {
}
