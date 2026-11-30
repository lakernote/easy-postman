package com.laker.postman.performance.runtime;

import com.laker.postman.performance.core.runtime.PerformanceRunHandle;
import org.testng.annotations.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class PerformanceRunExecutionControlTest {

    @Test
    public void stopBeforeStartCannotBeOverriddenByStartingRun() {
        PerformanceRunExecutionControl control = new PerformanceRunExecutionControl();

        control.stop();
        control.setRunning(true);

        assertFalse(control.isRunning());
        assertTrue(control.isStopRequested());
    }

    @Test
    public void handleBoundAfterStopIsStoppedImmediately() {
        PerformanceRunExecutionControl control = new PerformanceRunExecutionControl();
        AtomicInteger stopCalls = new AtomicInteger();

        control.stop();
        control.bind(new PerformanceRunHandle(null, stopCalls::incrementAndGet));

        assertEquals(stopCalls.get(), 1);
    }

    @Test
    public void runningCanToggleBeforeStop() {
        PerformanceRunExecutionControl control = new PerformanceRunExecutionControl();

        control.setRunning(false);
        control.setRunning(true);

        assertTrue(control.isRunning());
    }

    @Test
    public void concurrentStartCannotResurrectStoppedRun() throws Exception {
        for (int round = 0; round < 20_000; round++) {
            PerformanceRunExecutionControl control = new PerformanceRunExecutionControl();
            control.setRunning(false);
            java.util.concurrent.CountDownLatch go = new java.util.concurrent.CountDownLatch(1);
            Thread starter = new Thread(() -> {
                awaitQuietly(go);
                control.setRunning(true);
            });
            starter.start();
            go.countDown();
            control.stop();
            starter.join();
            assertFalse(control.isRunning(), "round " + round);
        }
    }

    private static void awaitQuietly(java.util.concurrent.CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
