package com.finguard;

import java.util.TimeZone;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class FinGuardApplication {

    public static void main(String[] args) {
        // Timestamps are UTC everywhere. This also avoids a startup failure on Windows in India, where
        // Java reports "Asia/Calcutta", a legacy name that the PostgreSQL 18 image rejects.
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        SpringApplication.run(FinGuardApplication.class, args);
    }
}
