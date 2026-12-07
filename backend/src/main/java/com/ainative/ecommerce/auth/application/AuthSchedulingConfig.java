package com.ainative.ecommerce.auth.application;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Enables Spring's scheduler for {@link LoginAttemptRetentionTask} (research.md R7). Spring's
 * built-in scheduling only; no job framework (plan.md → Open Issues #3).
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
public class AuthSchedulingConfig {
}
