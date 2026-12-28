package com.finguard.insights.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class DailyAlertCheckTest {

    private final AlertSettings settings = mock();
    private final AlertService alerts = mock();
    private final DailyAlertCheck check = new DailyAlertCheck(settings, alerts,
            Clock.fixed(Instant.parse("2026-12-28T18:30:00Z"), ZoneOffset.UTC));

    @Test
    void aProblemWithOneBusinessDoesNotStopTheOthers() {
        var broken = UUID.randomUUID();
        var healthy = UUID.randomUUID();
        when(settings.notCheckedSince(Instant.parse("2026-12-28T18:30:00Z"))).thenReturn(List.of(broken, healthy));
        when(alerts.check(broken)).thenThrow(new IllegalStateException("Broken on purpose"));
        check.run();
        verify(alerts).check(healthy);
    }

    @Test
    void theScheduleCanBeSwitchedOff() {
        var application = new ApplicationContextRunner().withBean(DailyAlertCheck.class, () -> check)
                .withUserConfiguration(DailyAlertSchedule.class);
        application.withPropertyValues("finguard.alerts.daily-check=true")
                .run(context -> assertThat(context).hasSingleBean(DailyAlertSchedule.class));
        application.withPropertyValues("finguard.alerts.daily-check=false")
                .run(context -> assertThat(context).doesNotHaveBean(DailyAlertSchedule.class));
    }
}
