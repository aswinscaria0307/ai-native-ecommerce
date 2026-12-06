package com.ainative.ecommerce.common.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The application {@link Clock}. Time-dependent code takes it by injection instead of calling
 * {@code Instant.now()}, so tests can control time (plan.md → Testing Approach).
 */
@Configuration(proxyBeanMethods = false)
public class TimeConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
