package com.spring.app.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Background jobs: the webhook sender (WebhookDispatcher). */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
