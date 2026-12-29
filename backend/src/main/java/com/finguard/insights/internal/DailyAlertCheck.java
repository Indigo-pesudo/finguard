package com.finguard.insights.internal;

import com.finguard.shared.BusinessDates;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Checks every business that has not been checked today, in India. {@link DailyAlertSchedule} decides when. */
@Component
class DailyAlertCheck {

    private static final Logger log = LoggerFactory.getLogger(DailyAlertCheck.class);

    private final AlertSettings settings;
    private final AlertService alerts;
    private final Clock clock;

    DailyAlertCheck(AlertSettings settings, AlertService alerts, Clock clock) {
        this.settings = settings;
        this.alerts = alerts;
        this.clock = clock;
    }

    /** Each business has its own transaction, so a problem with one does not stop the others. */
    void run() {
        var midnight = BusinessDates.startOfDay(BusinessDates.today(clock));
        for (var organizationId : settings.notCheckedSince(midnight)) {
            try {
                alerts.check(organizationId);
            } catch (RuntimeException e) {
                log.error("The daily alert check of business {} failed. It is tried again in an hour.",
                        organizationId, e);
            }
        }
    }
}
