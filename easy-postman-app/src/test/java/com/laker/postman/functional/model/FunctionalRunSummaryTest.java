package com.laker.postman.functional.model;

import com.laker.postman.functional.execution.FunctionalRequestExecutor;
import org.testng.annotations.Test;

import java.util.Map;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

public class FunctionalRunSummaryTest {

    @Test
    public void shouldAverageRequestCostsAndCountRequestsWithoutTestsAsSuccessful() {
        BatchExecutionHistory history = new BatchExecutionHistory();
        IterationResult iteration = new IterationResult(0, Map.of());
        iteration.addRequestResult(result(20L, "200", AssertionResult.NO_TESTS));
        iteration.addRequestResult(result(30L, "200", AssertionResult.PASS));
        iteration.addRequestResult(result(40L, "500", AssertionResult.FAIL));
        iteration.addRequestResult(result(0L, FunctionalRequestExecutor.ERROR, AssertionResult.NO_TESTS));
        iteration.complete();
        history.addIteration(iteration);
        history.complete();

        FunctionalRunSummary summary = FunctionalRunSummary.of(history);

        assertEquals(summary.getRequests(), 4);
        assertEquals(summary.getFailedRequests(), 2);
        assertEquals(summary.getSuccessRate(), 50.0, 0.001);
        assertEquals(summary.getAverageCostMs(), 30L);
        assertTrue(summary.isCompleted());
    }

    @Test
    public void shouldReportElapsedTimeWhileRunIsInProgress() throws Exception {
        BatchExecutionHistory history = new BatchExecutionHistory();
        Thread.sleep(5L);

        FunctionalRunSummary summary = FunctionalRunSummary.of(history);

        assertFalse(summary.isCompleted());
        assertTrue(summary.getTotalTimeMs() >= 5L, "totalTimeMs=" + summary.getTotalTimeMs());
        assertEquals(summary.getRequests(), 0);
    }

    private static RequestResult result(long cost, String status, AssertionResult assertion) {
        return new RequestResult("request", "GET", "https://example.test", null, null,
                cost, status, assertion, null, null);
    }
}
