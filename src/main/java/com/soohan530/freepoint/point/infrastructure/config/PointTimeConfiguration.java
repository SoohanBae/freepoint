package com.soohan530.freepoint.point.infrastructure.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class PointTimeConfiguration {

	@Bean
	public Clock pointClock() {
		return Clock.systemDefaultZone();
	}
}
