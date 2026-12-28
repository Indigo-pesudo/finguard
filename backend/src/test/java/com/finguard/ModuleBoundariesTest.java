package com.finguard;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

/** Modules may use only each other's public classes, never "internal" packages, and never in a circle. */
class ModuleBoundariesTest {

    @Test
    void modulesRespectTheirBoundaries() {
        ApplicationModules.of(FinGuardApplication.class).verify();
    }
}
