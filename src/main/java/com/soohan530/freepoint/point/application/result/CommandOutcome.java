package com.soohan530.freepoint.point.application.result;

public record CommandOutcome<T>(T result, boolean newlyCreated) {

	public static <T> CommandOutcome<T> created(T result) {
		return new CommandOutcome<>(result, true);
	}

	public static <T> CommandOutcome<T> replayed(T result) {
		return new CommandOutcome<>(result, false);
	}
}
