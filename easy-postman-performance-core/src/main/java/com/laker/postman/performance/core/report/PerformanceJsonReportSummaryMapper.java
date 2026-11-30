package com.laker.postman.performance.core.report;

import com.laker.postman.performance.core.model.DurationHistogramPercentiles;
import com.laker.postman.performance.core.model.PerformanceProtocol;
import com.laker.postman.performance.core.run.PerformanceRunStatus;
import lombok.experimental.UtilityClass;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

@UtilityClass
public class PerformanceJsonReportSummaryMapper {

    public Map<String, PerformanceJsonReportProtocol> emptyProtocols() {
        Map<String, PerformanceJsonReportProtocol> protocols = new LinkedHashMap<>();
        for (PerformanceProtocol protocol : PerformanceProtocol.values()) {
            protocols.put(protocol.name(), PerformanceJsonReportProtocol.builder()
                    .protocol(protocol.name())
                    .total(PerformanceJsonReportApi.builder().protocol(protocol.name()).build())
                    .apis(List.of())
                    .build());
        }
        return protocols;
    }

    public PerformanceJsonReport merge(String runId,
                                       String source,
                                       String status,
                                       String planPath,
                                       List<PerformanceJsonReport> reports) {
        long total = 0;
        long success = 0;
        long failed = 0;
        long start = 0;
        long end = 0;
        boolean stopped = false;
        StringBuilder errors = new StringBuilder();
        if (reports != null) {
            for (PerformanceJsonReport report : reports) {
                if (report == null) {
                    continue;
                }
                PerformanceJsonReportSummary summary = report.getSummary();
                if (summary != null) {
                    total += summary.getTotalRequests();
                    success += summary.getSuccessRequests();
                    failed += summary.getFailedRequests();
                }
                PerformanceJsonReportMetadata metadata = report.getMetadata();
                if (metadata != null) {
                    if (metadata.getStartTimeMs() > 0 && (start == 0 || metadata.getStartTimeMs() < start)) {
                        start = metadata.getStartTimeMs();
                    }
                    end = Math.max(end, metadata.getEndTimeMs());
                    stopped = stopped || metadata.isStopped();
                    if (metadata.getError() != null && !metadata.getError().isBlank()) {
                        appendError(errors, metadata.getSource(), metadata.getError());
                    }
                    String failureSummary = PerformanceJsonReportStatusResolver.withFailureSummary(null, summary);
                    if (failureSummary != null && !failureSummary.isBlank()) {
                        appendError(errors, metadata.getSource(), failureSummary);
                    }
                }
            }
        }
        String resolvedStatus = PerformanceJsonReportStatusResolver.resolve(
                status,
                stopped,
                errors.toString(),
                PerformanceJsonReportSummary.builder()
                        .totalRequests(total)
                        .successRequests(success)
                        .failedRequests(failed)
                        .build()
        );
        return PerformanceJsonReport.builder()
                .metadata(PerformanceJsonReportMetadata.builder()
                        .runId(runId)
                        .source(source)
                        .status(resolvedStatus)
                        .planPath(planPath)
                        .startTimeMs(start)
                        .endTimeMs(end)
                        .stopped(stopped)
                        .error(errors.toString())
                        .build())
                .summary(PerformanceJsonReportSummary.builder()
                        .totalRequests(total)
                        .successRequests(success)
                        .build())
                .protocols(mergeProtocols(reports))
                .build();
    }

    private void appendError(StringBuilder errors, String source, String error) {
        if (error == null || error.isBlank()) {
            return;
        }
        if (!errors.isEmpty()) {
            errors.append("; ");
        }
        if (source != null && !source.isBlank()) {
            errors.append(source).append(": ");
        }
        errors.append(error);
    }

    private Map<String, PerformanceJsonReportProtocol> mergeProtocols(List<PerformanceJsonReport> reports) {
        Map<String, PerformanceJsonReportProtocol> result = emptyProtocols();
        Map<String, MutableProtocol> protocols = new LinkedHashMap<>();
        for (PerformanceProtocol protocol : PerformanceProtocol.values()) {
            protocols.put(protocol.name(), new MutableProtocol(protocol.name()));
        }
        if (reports != null) {
            for (PerformanceJsonReport report : reports) {
                if (report == null || report.getProtocols() == null) {
                    continue;
                }
                for (Map.Entry<String, PerformanceJsonReportProtocol> entry : report.getProtocols().entrySet()) {
                    MutableProtocol protocol = protocols.computeIfAbsent(entry.getKey(), MutableProtocol::new);
                    protocol.add(entry.getValue());
                }
            }
        }
        for (Map.Entry<String, MutableProtocol> entry : protocols.entrySet()) {
            result.put(entry.getKey(), entry.getValue().toProtocol());
        }
        return result;
    }

    private static final class MutableProtocol {
        private final String protocol;
        private final MutableApi total;
        private final Map<String, MutableApi> apis = new LinkedHashMap<>();

        private MutableProtocol(String protocol) {
            this.protocol = protocol == null ? "" : protocol;
            this.total = new MutableApi(this.protocol, "", this.protocol + " Total");
        }

        private void add(PerformanceJsonReportProtocol source) {
            if (source == null) {
                return;
            }
            total.add(source.getTotal());
            if (source.getApis() == null) {
                return;
            }
            for (PerformanceJsonReportApi api : source.getApis()) {
                if (api == null) {
                    continue;
                }
                String key = api.getApiId().isBlank() ? api.getName() : api.getApiId();
                apis.computeIfAbsent(key, ignored -> new MutableApi(protocol, api.getApiId(), api.getName()))
                        .add(api);
            }
        }

        private PerformanceJsonReportProtocol toProtocol() {
            List<PerformanceJsonReportApi> apiRows = new ArrayList<>();
            for (MutableApi api : apis.values()) {
                apiRows.add(api.toApi());
            }
            return PerformanceJsonReportProtocol.builder()
                    .protocol(protocol)
                    .total(total.toApi())
                    .apis(apiRows)
                    .build();
        }
    }

    private static final class MutableApi {
        private final String protocol;
        private String apiId;
        private String name;
        private long total;
        private long success;
        private double reportedSamplesPerSecond;
        private long firstSampleStartTimeMs;
        private long lastSampleEndTimeMs;
        private long sentMessages;
        private long receivedMessages;
        private long matchedMessages;
        private double reportedSendRate;
        private double reportedReceiveRate;
        private double reportedMatchedRate;
        private long sentBytes;
        private long receivedBytes;
        private double reportedSentBytesPerSecond;
        private double reportedReceivedBytesPerSecond;
        private final MutableDuration duration = new MutableDuration();
        private final MutableDuration firstLatency = new MutableDuration();

        private MutableApi(String protocol, String apiId, String name) {
            this.protocol = protocol == null ? "" : protocol;
            this.apiId = apiId == null ? "" : apiId;
            this.name = name == null ? "" : name;
        }

        private void add(PerformanceJsonReportApi api) {
            if (api == null || api.getTotal() == 0 && api.getSuccess() == 0 && api.getFailed() == 0) {
                return;
            }
            if (apiId.isBlank() && api.getApiId() != null && !api.getApiId().isBlank()) {
                apiId = api.getApiId();
            }
            if (name.isBlank() && api.getName() != null && !api.getName().isBlank()) {
                name = api.getName();
            }
            total += api.getTotal();
            success += api.getSuccess();
            reportedSamplesPerSecond += api.getSamplesPerSecond();
            mergeSampleWindow(api.getFirstSampleStartTimeMs(), api.getLastSampleEndTimeMs());
            if (api.getStream() != null) {
                sentMessages += api.getStream().getSentMessages();
                receivedMessages += api.getStream().getReceivedMessages();
                matchedMessages += api.getStream().getMatchedMessages();
                reportedSendRate += api.getStream().getSendRate();
                reportedReceiveRate += api.getStream().getReceiveRate();
                reportedMatchedRate += api.getStream().getMatchedRate();
            }
            if (api.getBytes() != null) {
                sentBytes += api.getBytes().getSentBytes();
                receivedBytes += api.getBytes().getReceivedBytes();
                reportedSentBytesPerSecond += api.getBytes().getSentBytesPerSecond();
                reportedReceivedBytesPerSecond += api.getBytes().getReceivedBytesPerSecond();
            }
            duration.add(api.getDurationMs(), api.getTotal());
            firstLatency.add(api.getFirstMessageLatencyMs(), firstLatencyWeight(api.getFirstMessageLatencyMs(), api.getTotal()));
        }

        private void mergeSampleWindow(long first, long last) {
            if (first <= 0 || last <= 0) {
                return;
            }
            firstSampleStartTimeMs = firstSampleStartTimeMs == 0 ? first : Math.min(firstSampleStartTimeMs, first);
            lastSampleEndTimeMs = Math.max(lastSampleEndTimeMs, last);
        }

        private PerformanceJsonReportApi toApi() {
            double samplesPerSecond = rate(total, reportedSamplesPerSecond);
            double sendRate = rate(sentMessages, reportedSendRate);
            double receiveRate = rate(receivedMessages, reportedReceiveRate);
            double matchedRate = rate(matchedMessages, reportedMatchedRate);
            double sentBytesPerSecond = rate(sentBytes, reportedSentBytesPerSecond);
            double receivedBytesPerSecond = rate(receivedBytes, reportedReceivedBytesPerSecond);
            return PerformanceJsonReportApi.builder()
                    .apiId(apiId)
                    .name(name)
                    .protocol(protocol)
                    .total(total)
                    .success(success)
                    .failed(Math.max(0L, total - success))
                    .samplesPerSecond(samplesPerSecond)
                    .firstSampleStartTimeMs(firstSampleStartTimeMs)
                    .lastSampleEndTimeMs(lastSampleEndTimeMs)
                    .durationMs(duration.toDuration())
                    .bytes(PerformanceJsonReportBytes.builder()
                            .sentBytes(sentBytes)
                            .receivedBytes(receivedBytes)
                            .sentBytesPerSecond(sentBytesPerSecond)
                            .receivedBytesPerSecond(receivedBytesPerSecond)
                            .avgReceivedBytes(total == 0 ? 0 : receivedBytes / total)
                            .build())
                    .stream(PerformanceJsonReportStream.builder()
                            .sentMessages(sentMessages)
                            .receivedMessages(receivedMessages)
                            .matchedMessages(matchedMessages)
                            .sendRate(sendRate)
                            .receiveRate(receiveRate)
                            .matchedRate(matchedRate)
                            .build())
                    .firstMessageLatencyMs(firstLatency.toDuration())
                    .build();
        }

        private double rate(long count, double reportedRate) {
            if (count <= 0) {
                return 0D;
            }
            if (firstSampleStartTimeMs <= 0 || lastSampleEndTimeMs <= 0) {
                return reportedRate;
            }
            long spanMs = Math.max(1L, lastSampleEndTimeMs - firstSampleStartTimeMs);
            return count * 1000.0 / spanMs;
        }

        /**
         * 首条消息延迟只来自真正收到首条消息的会话：直方图总数就是这些会话数（含 0 ms）。
         * 旧 worker 没有直方图，只能按“有非零延迟则用总会话数”近似。
         */
        private static long firstLatencyWeight(PerformanceJsonReportDuration duration, long fallback) {
            if (duration == null) {
                return 0L;
            }
            long histogramCount = duration.getHistogram().values().stream().mapToLong(Long::longValue).sum();
            if (histogramCount > 0) {
                return histogramCount;
            }
            return duration.getAvg() > 0 || duration.getMax() > 0 ? fallback : 0L;
        }
    }

    private static final class MutableDuration {
        private double weightedSum;
        private long avgWeight;
        private boolean hasData;
        private long min;
        private long max;
        private final Map<Long, Long> histogram = new TreeMap<>();
        // 含旧 worker 近似分布的直方图，仅用于计算分位数，不对外输出。
        private final Map<Long, Long> approximateHistogram = new TreeMap<>();
        private boolean missingHistogram;

        /**
         * 以样本数判断是否有数据：0 ms 是合法耗时，不能当作"缺失"跳过。
         */
        private void add(PerformanceJsonReportDuration duration, long weight) {
            if (duration == null || weight <= 0) {
                return;
            }
            weightedSum += (double) duration.getAvg() * weight;
            avgWeight += weight;
            min = hasData ? Math.min(min, duration.getMin()) : duration.getMin();
            max = hasData ? Math.max(max, duration.getMax()) : duration.getMax();
            hasData = true;
            if (duration.getHistogram().isEmpty()) {
                // 旧 worker 报告没有直方图：按它自己的 P90/P95/P99/最大值把样本数摊开，按样本权重参与合并。
                missingHistogram = true;
                addApproximateBuckets(duration, weight);
            } else {
                duration.getHistogram().forEach((upperBound, count) -> {
                    histogram.merge(upperBound, count, Long::sum);
                    approximateHistogram.merge(upperBound, count, Long::sum);
                });
            }
        }

        private void addApproximateBuckets(PerformanceJsonReportDuration duration, long weight) {
            long upToP90 = (long) Math.ceil(weight * 0.90);
            long upToP95 = (long) Math.ceil(weight * 0.95);
            long upToP99 = (long) Math.ceil(weight * 0.99);
            mergeApproximate(duration.getP90(), upToP90);
            mergeApproximate(duration.getP95(), upToP95 - upToP90);
            mergeApproximate(duration.getP99(), upToP99 - upToP95);
            mergeApproximate(duration.getMax(), weight - upToP99);
        }

        private void mergeApproximate(long valueMs, long count) {
            if (count > 0) {
                approximateHistogram.merge(Math.max(0L, valueMs), count, Long::sum);
            }
        }

        private PerformanceJsonReportDuration toDuration() {
            boolean exact = !missingHistogram && !histogram.isEmpty();
            return PerformanceJsonReportDuration.builder()
                    .avg(avgWeight <= 0 ? 0L : Math.round(weightedSum / avgWeight))
                    .min(min)
                    .max(max)
                    .p90(DurationHistogramPercentiles.percentile(approximateHistogram, 0.90, max))
                    .p95(DurationHistogramPercentiles.percentile(approximateHistogram, 0.95, max))
                    .p99(DurationHistogramPercentiles.percentile(approximateHistogram, 0.99, max))
                    .histogram(exact ? histogram : Map.of())
                    .build();
        }
    }

}
