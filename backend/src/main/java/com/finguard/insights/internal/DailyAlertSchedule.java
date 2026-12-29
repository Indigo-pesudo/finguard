package com.finguard.insights.internal;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Looks every hour for businesses to check, instead of once at night, because the computer may be off then. Tests
 * switch it off, so that no check runs at a moment they did not choose.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "finguard.alerts.daily-check", havingValue = "true")
class DailyAlertSchedule {

    private final DailyAlertCheck check;

    DailyAlertSchedule(DailyAlertCheck check) {
        this.check = check;
    }

    @Scheduled(initialDelayString = "PT1M", fixedDelayString = "PT1H")
    void run() {
        check.run();
    }
}
