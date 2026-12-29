-- Goes up when an Owner changes the limits, so nobody overwrites limits they have not seen. Checks do not change it.
ALTER TABLE alert_settings ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
