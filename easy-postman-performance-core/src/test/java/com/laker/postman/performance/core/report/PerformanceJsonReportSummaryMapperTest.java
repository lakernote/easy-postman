package com.laker.postman.performance.core.report;

import com.laker.postman.performance.core.run.PerformanceRunStatus;
import org.testng.annotations.Test;

import java.util.List;
import java.util.Map;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

public class PerformanceJsonReportSummaryMapperTest {

    @Test
    public void shouldPromoteMergedReportToFailedWhenAnyWorkerHasRequestFailures() {
        PerformanceJsonReport report = PerformanceJsonReport.builder()
                .metadata(PerformanceJsonReportMetadata.builder()
                        .source("127.0.0.1:19091")
                        .status(PerformanceRunStatus.SUCCESS)
                        .build())
                .summary(PerformanceJsonReportSummary.builder()
                        .totalRequests(10L)
                        .successRequests(9L)
                        .failedRequests(1L)
                        .build())
                .protocols(PerformanceJsonReportSummaryMapper.emptyProtocols())
                .build();

        PerformanceJsonReport merged = PerformanceJsonReportSummaryMapper.merge(
                "run-1",
                "master",
                PerformanceRunStatus.SUCCESS,
                "plan.json",
                List.of(report)
        );

        assertEquals(merged.getMetadata().getStatus(), PerformanceRunStatus.FAILED);
        assertEquals(merged.getSummary().getFailedRequests(), 1L);
        assertTrue(merged.getMetadata().getError().contains("127.0.0.1:19091: Request failures: 1"));
    }

    @Test
    public void shouldRecalculateDistributedQpsFromGlobalSampleWindow() {
        PerformanceJsonReportApi leftApi = httpApi("search", "Search", 60, 1_000L, 4_000L,
                20.0, 6_000L, 12_000L);
        PerformanceJsonReportApi rightApi = httpApi("search", "Search", 40, 2_000L, 6_000L,
                10.0, 4_000L, 8_000L);
        PerformanceJsonReport left = report("worker-a", leftApi);
        PerformanceJsonReport right = report("worker-b", rightApi);

        PerformanceJsonReport merged = PerformanceJsonReportSummaryMapper.merge(
                "run-1",
                "master",
                PerformanceRunStatus.SUCCESS,
                "plan.json",
                List.of(left, right)
        );

        PerformanceJsonReportApi mergedApi = merged.getProtocols().get("HTTP").getApis().get(0);
        PerformanceJsonReportApi mergedTotal = merged.getProtocols().get("HTTP").getTotal();

        assertEquals(mergedApi.getTotal(), 100L);
        assertEquals(mergedApi.getFirstSampleStartTimeMs(), 1_000L);
        assertEquals(mergedApi.getLastSampleEndTimeMs(), 6_000L);
        assertEquals(mergedApi.getSamplesPerSecond(), 20.0);
        assertEquals(mergedApi.getBytes().getSentBytes(), 10_000L);
        assertEquals(mergedApi.getBytes().getReceivedBytes(), 20_000L);
        assertEquals(mergedApi.getBytes().getSentBytesPerSecond(), 2_000.0);
        assertEquals(mergedApi.getBytes().getReceivedBytesPerSecond(), 4_000.0);
        assertEquals(mergedApi.getBytes().getAvgReceivedBytes(), 200L);
        assertEquals(mergedTotal.getSamplesPerSecond(), 20.0);
    }

    @Test
    public void shouldMergeWorkerHistogramsIntoGlobalPercentiles() {
        PerformanceJsonReportApi fastApi = apiWithDuration(1_000, PerformanceJsonReportDuration.builder()
                .avg(1L).min(1L).max(1L).p90(1L).p95(1L).p99(1L)
                .histogram(Map.of(1L, 1_000L))
                .build());
        PerformanceJsonReportApi slowApi = apiWithDuration(1, PerformanceJsonReportDuration.builder()
                .avg(1_000L).min(1_000L).max(1_000L).p90(1_000L).p95(1_000L).p99(1_000L)
                .histogram(Map.of(1_000L, 1L))
                .build());
        PerformanceJsonReportJsonStorage storage = new PerformanceJsonReportJsonStorage();
        PerformanceJsonReport left = storage.fromJson(storage.toJson(report("worker-a", fastApi)));
        PerformanceJsonReport right = storage.fromJson(storage.toJson(report("worker-b", slowApi)));

        PerformanceJsonReport merged = PerformanceJsonReportSummaryMapper.merge(
                "run-1", "master", PerformanceRunStatus.SUCCESS, "plan.json", List.of(left, right));

        PerformanceJsonReportDuration duration = merged.getProtocols().get("HTTP").getApis().get(0).getDurationMs();
        assertEquals(duration.getP90(), 1L);
        assertEquals(duration.getP95(), 1L);
        assertEquals(duration.getP99(), 1L);
        assertEquals(duration.getMax(), 1_000L);
        assertEquals(duration.getHistogram(), Map.of(1L, 1_000L, 1_000L, 1L));
    }

    @Test
    public void shouldWeightLegacyWorkerPercentilesBySampleCountWhenHistogramIsMissing() {
        PerformanceJsonReportApi legacyFastApi = apiWithDuration(1_000, PerformanceJsonReportDuration.builder()
                .avg(0L).min(0L).max(0L).p90(0L).p95(0L).p99(0L)
                .build());
        PerformanceJsonReportApi slowApi = apiWithDuration(1, PerformanceJsonReportDuration.builder()
                .avg(1_000L).min(1_000L).max(1_000L).p90(1_000L).p95(1_000L).p99(1_000L)
                .histogram(Map.of(1_000L, 1L))
                .build());

        PerformanceJsonReport merged = PerformanceJsonReportSummaryMapper.merge(
                "run-1", "master", PerformanceRunStatus.SUCCESS, "plan.json",
                List.of(report("worker-a", legacyFastApi), report("worker-b", slowApi)));

        PerformanceJsonReportDuration duration = merged.getProtocols().get("HTTP").getApis().get(0).getDurationMs();
        assertEquals(duration.getP95(), 0L);
        assertEquals(duration.getP99(), 0L);
        assertEquals(duration.getMax(), 1_000L);
        assertTrue(duration.getHistogram().isEmpty());
    }

    @Test
    public void shouldKeepZeroMillisecondSamplesInMinAndAverage() {
        PerformanceJsonReportApi zeroApi = apiWithDuration(1_000, PerformanceJsonReportDuration.builder()
                .avg(0L).min(0L).max(0L).p90(0L).p95(0L).p99(0L)
                .histogram(Map.of(0L, 1_000L))
                .build());
        PerformanceJsonReportApi slowApi = apiWithDuration(1, PerformanceJsonReportDuration.builder()
                .avg(1_000L).min(1_000L).max(1_000L).p90(1_000L).p95(1_000L).p99(1_000L)
                .histogram(Map.of(1_000L, 1L))
                .build());

        PerformanceJsonReport merged = PerformanceJsonReportSummaryMapper.merge(
                "run-1", "master", PerformanceRunStatus.SUCCESS, "plan.json",
                List.of(report("worker-a", zeroApi), report("worker-b", slowApi)));

        PerformanceJsonReportDuration duration = merged.getProtocols().get("HTTP").getApis().get(0).getDurationMs();
        assertEquals(duration.getMin(), 0L);
        assertEquals(duration.getAvg(), 1L);
        assertEquals(duration.getP95(), 0L);
        assertEquals(duration.getMax(), 1_000L);
    }

    @Test
    public void firstMessageLatencyShouldWeightByReceivedFirstMessagesIncludingZeroMs() {
        PerformanceJsonReportApi zeroApi = firstLatencyApi(1_000, PerformanceJsonReportDuration.builder()
                .avg(0L).min(0L).max(0L).p90(0L).p95(0L).p99(0L)
                .histogram(Map.of(0L, 1_000L))
                .build());
        PerformanceJsonReportApi slowApi = firstLatencyApi(1, PerformanceJsonReportDuration.builder()
                .avg(1_000L).min(1_000L).max(1_000L).p90(1_000L).p95(1_000L).p99(1_000L)
                .histogram(Map.of(1_000L, 1L))
                .build());

        PerformanceJsonReportDuration latency = mergedFirstLatency(zeroApi, slowApi);

        assertEquals(latency.getP95(), 0L);
        assertEquals(latency.getMin(), 0L);
        assertEquals(latency.getAvg(), 1L);
    }

    @Test
    public void firstMessageLatencyShouldNotUseTotalSessionsAsWeight() {
        // worker-a 有 1000 个会话但只有 1 个收到首条消息
        PerformanceJsonReportApi manySessions = firstLatencyApi(1_000, PerformanceJsonReportDuration.builder()
                .avg(1L).min(1L).max(1L).p90(1L).p95(1L).p99(1L)
                .histogram(Map.of(1L, 1L))
                .build());
        PerformanceJsonReportApi oneSession = firstLatencyApi(1, PerformanceJsonReportDuration.builder()
                .avg(1_000L).min(1_000L).max(1_000L).p90(1_000L).p95(1_000L).p99(1_000L)
                .histogram(Map.of(1_000L, 1L))
                .build());

        assertEquals(mergedFirstLatency(manySessions, oneSession).getAvg(), 501L);
    }

    private static PerformanceJsonReportDuration mergedFirstLatency(PerformanceJsonReportApi a, PerformanceJsonReportApi b) {
        PerformanceJsonReport merged = PerformanceJsonReportSummaryMapper.merge(
                "run-1", "master", PerformanceRunStatus.SUCCESS, "plan.json",
                List.of(report("worker-a", a), report("worker-b", b)));
        return merged.getProtocols().get("HTTP").getApis().get(0).getFirstMessageLatencyMs();
    }

    private static PerformanceJsonReportApi firstLatencyApi(long total, PerformanceJsonReportDuration latency) {
        return PerformanceJsonReportApi.builder()
                .apiId("stream")
                .name("Stream")
                .protocol("HTTP")
                .total(total)
                .success(total)
                .firstSampleStartTimeMs(1_000L)
                .lastSampleEndTimeMs(2_000L)
                .firstMessageLatencyMs(latency)
                .build();
    }

    private static PerformanceJsonReportApi apiWithDuration(long total, PerformanceJsonReportDuration duration) {
        return PerformanceJsonReportApi.builder()
                .apiId("search")
                .name("Search")
                .protocol("HTTP")
                .total(total)
                .success(total)
                .firstSampleStartTimeMs(1_000L)
                .lastSampleEndTimeMs(2_000L)
                .durationMs(duration)
                .build();
    }

    private static PerformanceJsonReport report(String source, PerformanceJsonReportApi api) {
        return PerformanceJsonReport.builder()
                .metadata(PerformanceJsonReportMetadata.builder()
                        .source(source)
                        .status(PerformanceRunStatus.SUCCESS)
                        .build())
                .summary(PerformanceJsonReportSummary.builder()
                        .totalRequests(api.getTotal())
                        .successRequests(api.getSuccess())
                        .build())
                .protocols(java.util.Map.of("HTTP", PerformanceJsonReportProtocol.builder()
                        .protocol("HTTP")
                        .total(api)
                        .apis(List.of(api))
                        .build()))
                .build();
    }

    private static PerformanceJsonReportApi httpApi(String apiId,
                                                    String name,
                                                    long total,
                                                    long firstSampleStartTimeMs,
                                                    long lastSampleEndTimeMs,
                                                    double samplesPerSecond,
                                                    long sentBytes,
                                                    long receivedBytes) {
        return PerformanceJsonReportApi.builder()
                .apiId(apiId)
                .name(name)
                .protocol("HTTP")
                .total(total)
                .success(total)
                .samplesPerSecond(samplesPerSecond)
                .firstSampleStartTimeMs(firstSampleStartTimeMs)
                .lastSampleEndTimeMs(lastSampleEndTimeMs)
                .bytes(PerformanceJsonReportBytes.builder()
                        .sentBytes(sentBytes)
                        .receivedBytes(receivedBytes)
                        .build())
                .durationMs(PerformanceJsonReportDuration.builder().avg(10L).min(10L).max(10L).build())
                .build();
    }
}
