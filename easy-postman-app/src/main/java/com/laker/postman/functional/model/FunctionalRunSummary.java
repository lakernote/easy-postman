package com.laker.postman.functional.model;

import com.laker.postman.functional.execution.FunctionalRequestExecutor;
import lombok.Value;

import java.util.List;

/**
 * Overview numbers for a functional run. Request success follows the CLI rule: a request fails when
 * it was not executed successfully or one of its assertions failed; requests without tests still count.
 */
@Value
public class FunctionalRunSummary {
    int iterations;
    int requests;
    int failedRequests;
    double successRate;
    long averageCostMs;
    long totalTimeMs;
    boolean completed;

    public static FunctionalRunSummary of(BatchExecutionHistory history) {
        List<RequestResult> results = history.getIterations().stream()
                .flatMap(iteration -> iteration.getRequestResults().stream())
                .toList();
        int failed = (int) results.stream().filter(FunctionalRunSummary::isRequestFailed).count();
        double successRate = results.isEmpty() ? 0D : (results.size() - failed) * 100D / results.size();
        long averageCostMs = Math.round(results.stream()
                .filter(result -> !FunctionalRequestExecutor.ERROR.equals(result.getStatus()))
                .mapToLong(RequestResult::getCost)
                .average()
                .orElse(0D));
        return new FunctionalRunSummary(
                history.getIterations().size(),
                results.size(),
                failed,
                successRate,
                averageCostMs,
                history.getExecutionTime(),
                history.isCompleted()
        );
    }

    public static boolean isRequestFailed(RequestResult result) {
        return result.getAssertion() == AssertionResult.FAIL
                || FunctionalRequestExecutor.ERROR.equals(result.getStatus());
    }
}
