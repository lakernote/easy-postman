package com.laker.postman.performance.core.threadgroup;

import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;

public class SpikePhaseDurationsTest {

    @Test
    public void shouldKeepConfiguredSecondsWhenPhasesFitDuration() {
        SpikePhaseDurations phases = SpikePhaseDurations.resolve(10, 5, 10, 120);

        assertEquals(phases.rampUpSeconds(), 10);
        assertEquals(phases.holdSeconds(), 5);
        assertEquals(phases.rampDownSeconds(), 10);
    }

    @Test
    public void shouldCompressPhasesWhenTheyExceedDuration() {
        SpikePhaseDurations phases = SpikePhaseDurations.resolve(20, 20, 20, 30);

        assertEquals(phases.rampUpSeconds() + phases.holdSeconds() + phases.rampDownSeconds(), 30);
        assertEquals(phases.rampUpSeconds(), 10);
    }
}
