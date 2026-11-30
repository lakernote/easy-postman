package com.laker.postman.performance.master;

import com.laker.postman.performance.core.report.PerformanceJsonReport;
import com.laker.postman.performance.core.report.PerformanceJsonReportMetadata;
import com.laker.postman.performance.core.report.PerformanceJsonReportSummary;
import com.laker.postman.performance.core.report.PerformanceJsonReportSummaryMapper;
import com.laker.postman.performance.core.run.PerformanceRunPlan;
import com.laker.postman.performance.core.run.PerformanceRunPlanJsonStorage;
import com.laker.postman.performance.core.run.PerformanceRunStatus;
import com.laker.postman.performance.core.worker.PerformanceWorkerAssignment;
import com.laker.postman.performance.core.worker.PerformanceWorkerAssignmentPlanner;
import com.laker.postman.performance.core.worker.PerformanceWorkerEndpoint;
import com.laker.postman.performance.core.worker.PerformanceWorkerHealthResponse;
import com.laker.postman.performance.core.worker.PerformanceWorkerProtocol;
import com.laker.postman.performance.core.worker.PerformanceWorkerRunRequest;
import com.laker.postman.performance.core.worker.PerformanceWorkerRunStatusResponse;
import com.laker.postman.performance.master.PerformanceWorkerReportCollector.PerformanceWorkerReportResult;
import lombok.extern.slf4j.Slf4j;

import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

@Slf4j
public class PerformanceMasterRunExecutor {
    private static final int STOP_ATTEMPTS = 3;
    private static final long STOP_RETRY_BACKOFF_MS = 200L;
    private final PerformanceWorkerAssignmentPlanner assignmentPlanner;
    private final PerformanceWorkerHttpClient workerClient;
    private final PerformanceWorkerReportCollector reportCollector;

    public PerformanceMasterRunExecutor() {
        this(new PerformanceWorkerAssignmentPlanner(), new PerformanceWorkerHttpClient());
    }

    PerformanceMasterRunExecutor(PerformanceWorkerAssignmentPlanner assignmentPlanner,
                                 PerformanceWorkerHttpClient workerClient) {
        this.assignmentPlanner = assignmentPlanner == null ? new PerformanceWorkerAssignmentPlanner() : assignmentPlanner;
        this.workerClient = workerClient == null ? new PerformanceWorkerHttpClient() : workerClient;
        this.reportCollector = new PerformanceWorkerReportCollector(this.workerClient);
    }

    public PerformanceJsonReport execute(PerformanceMasterOptions options) throws Exception {
        return execute(options, PerformanceMasterRunListener.NOOP);
    }

    public PerformanceJsonReport execute(PerformanceMasterOptions options,
                                         PerformanceMasterRunListener listener) throws Exception {
        if (options == null || options.getPlanPath() == null) {
            throw new IllegalArgumentException("--plan is required");
        }
        if (!Files.isRegularFile(options.getPlanPath())) {
            throw new IllegalArgumentException("Plan file does not exist: " + options.getPlanPath());
        }
        if (options.getWorkers().isEmpty()) {
            throw new IllegalArgumentException("--workers is required");
        }

        PerformanceRunPlan runPlan = new PerformanceRunPlanJsonStorage().load(options.getPlanPath());
        long masterStartTimeMs = System.currentTimeMillis();
        String runId = "run-" + masterStartTimeMs;
        long deadline = masterStartTimeMs + options.getTimeoutMs();
        validateWorkerProtocols(options.getWorkers(), deadline);
        List<PerformanceWorkerAssignment> assignments = assignmentPlanner.plan(runPlan, options.getWorkers(), runId);
        List<PerformanceWorkerEndpoint> submittedWorkers = new ArrayList<>();
        try {
            for (int i = 0; i < options.getWorkers().size(); i++) {
                PerformanceWorkerEndpoint endpoint = options.getWorkers().get(i);
                PerformanceWorkerAssignment assignment = assignments.get(i);
                // 提交响应可能丢失但 worker 已接单，因此提交前就纳入清理范围。
                submittedWorkers.add(endpoint);
                workerClient.submitRun(endpoint, PerformanceWorkerRunRequest.builder()
                        .runId(runId)
                        .plan(runPlan)
                        .assignment(assignment)
                        .build(), timeoutUntil(deadline));
            }

            waitForWorkers(options, runId, deadline, masterStartTimeMs, listener);
        } catch (Exception ex) {
            stopSubmittedWorkers(submittedWorkers, runId, ex);
            throw ex;
        }

        List<PerformanceJsonReport> reports = new ArrayList<>();
        String status = PerformanceRunStatus.SUCCESS;
        for (PerformanceWorkerEndpoint endpoint : options.getWorkers()) {
            PerformanceWorkerReportResult response = reportCollector.collect(endpoint, runId, timeoutUntil(deadline));
            if (!PerformanceRunStatus.SUCCESS.equals(response.status())) {
                status = PerformanceRunStatus.FAILED;
            }
            if (response.report() != null) {
                reports.add(response.report());
            } else if (response.error() != null && !response.error().isBlank()) {
                reports.add(workerErrorReport(endpoint, runId, response));
            }
        }
        return PerformanceJsonReportSummaryMapper.merge(
                runId,
                "master",
                status,
                options.getPlanPath().toString(),
                reports
        );
    }

    private void waitForWorkers(PerformanceMasterOptions options,
                                String runId,
                                long deadline,
                                long masterStartTimeMs,
                                PerformanceMasterRunListener listener) throws Exception {
        boolean allDone;
        do {
            allDone = true;
            List<PerformanceWorkerRunStatusResponse> statuses = new ArrayList<>();
            for (PerformanceWorkerEndpoint endpoint : options.getWorkers()) {
                PerformanceWorkerRunStatusResponse status = workerClient.status(endpoint, runId, false, timeoutUntil(deadline));
                statuses.add(status);
                if (!isTerminal(status.getStatus())) {
                    allDone = false;
                }
            }
            publishProgress(
                    listener,
                    runId,
                    options.getPlanPath().toString(),
                    masterStartTimeMs,
                    statuses,
                    options.getWorkers().size()
            );
            if (allDone) {
                return;
            }
            if (System.currentTimeMillis() >= deadline) {
                throw new IllegalStateException("Timed out waiting for workers");
            }
            Thread.sleep(options.getPollIntervalMs());
        } while (true);
    }

    private void publishProgress(PerformanceMasterRunListener listener,
                                 String runId,
                                 String planPath,
                                 long startTimeMs,
                                 List<PerformanceWorkerRunStatusResponse> statuses,
                                 int totalWorkers) {
        if (listener == null || listener == PerformanceMasterRunListener.NOOP) {
            return;
        }
        long totalRequests = 0L;
        long successRequests = 0L;
        long failedRequests = 0L;
        int activeUsers = 0;
        int totalUsers = 0;
        int completedWorkers = 0;
        double qps = 0D;
        for (PerformanceWorkerRunStatusResponse status : statuses) {
            if (status == null) {
                continue;
            }
            totalRequests += status.getTotalRequests();
            successRequests += status.getSuccessRequests();
            failedRequests += status.getFailedRequests();
            activeUsers += status.getActiveUsers();
            totalUsers += status.getTotalUsers();
            qps += status.getQps();
            if (isTerminal(status.getStatus())) {
                completedWorkers++;
            }
        }
        long now = System.currentTimeMillis();
        PerformanceJsonReport report = PerformanceJsonReport.builder()
                .metadata(PerformanceJsonReportMetadata.builder()
                        .runId(runId)
                        .source("master")
                        .status(PerformanceRunStatus.RUNNING)
                        .planPath(planPath)
                        .startTimeMs(startTimeMs)
                        .endTimeMs(now)
                        .elapsedTimeMs(Math.max(0L, now - startTimeMs))
                        .build())
                .summary(PerformanceJsonReportSummary.builder()
                        .totalRequests(totalRequests)
                        .successRequests(successRequests)
                        .failedRequests(failedRequests)
                        .build())
                .protocols(PerformanceJsonReportSummaryMapper.emptyProtocols())
                .build();
        try {
            listener.onProgress(new PerformanceMasterRunProgress(
                    report,
                    activeUsers,
                    totalUsers,
                    completedWorkers,
                    totalWorkers,
                    qps
            ));
        } catch (RuntimeException ex) {
            log.warn("Failed to publish live master performance report", ex);
        }
    }

    private boolean isTerminal(String status) {
        return PerformanceRunStatus.isTerminal(status);
    }

    private void validateWorkerProtocols(List<PerformanceWorkerEndpoint> workers, long deadline) throws Exception {
        for (PerformanceWorkerEndpoint worker : workers) {
            PerformanceWorkerHealthResponse health = workerClient.health(worker, timeoutUntil(deadline));
            if (health == null || !health.usesCurrentProtocol()) {
                String actualVersion = health == null || health.getWorkerProtocolVersion().isBlank()
                        ? "legacy"
                        : health.getWorkerProtocolVersion();
                throw new IllegalStateException("Worker " + endpointLabel(worker)
                        + " protocol mismatch: expected " + PerformanceWorkerProtocol.CURRENT_VERSION
                        + ", actual " + actualVersion);
            }
        }
    }

    private PerformanceJsonReport workerErrorReport(PerformanceWorkerEndpoint endpoint,
                                                    String runId,
                                                    PerformanceWorkerReportResult response) {
        return PerformanceJsonReport.builder()
                .metadata(PerformanceJsonReportMetadata.builder()
                        .runId(runId)
                        .source(endpoint.getHost() + ":" + endpoint.getPort())
                        .status(response.status())
                        .error(response.error())
                        .build())
                .protocols(PerformanceJsonReportSummaryMapper.emptyProtocols())
                .build();
    }

    private String endpointLabel(PerformanceWorkerEndpoint endpoint) {
        return endpoint == null ? "" : endpoint.getHost() + ":" + endpoint.getPort();
    }

    private void stopSubmittedWorkers(List<PerformanceWorkerEndpoint> submittedWorkers,
                                      String runId,
                                      Exception cause) {
        for (PerformanceWorkerEndpoint endpoint : submittedWorkers) {
            Exception lastFailure = null;
            for (int attempt = 1; attempt <= STOP_ATTEMPTS; attempt++) {
                try {
                    workerClient.stop(endpoint, runId, PerformanceWorkerHttpClient.DEFAULT_REQUEST_TIMEOUT);
                    lastFailure = null;
                    break;
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    lastFailure = interrupted;
                    break;
                } catch (Exception stopEx) {
                    lastFailure = stopEx;
                    if (attempt < STOP_ATTEMPTS && !sleepBeforeStopRetry()) {
                        break;
                    }
                }
            }
            if (lastFailure != null) {
                cause.addSuppressed(lastFailure);
            }
        }
    }

    private static boolean sleepBeforeStopRetry() {
        try {
            Thread.sleep(STOP_RETRY_BACKOFF_MS);
            return true;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private Duration timeoutUntil(long deadline) {
        return Duration.ofMillis(Math.max(1L, deadline - System.currentTimeMillis()));
    }
}
