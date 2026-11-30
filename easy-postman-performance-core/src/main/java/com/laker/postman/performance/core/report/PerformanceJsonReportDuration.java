package com.laker.postman.performance.core.report;

import lombok.Builder;
import lombok.Value;

import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;

@Value
public class PerformanceJsonReportDuration {
    long avg;
    long min;
    long max;
    long p90;
    long p95;
    long p99;
    /**
     * 稀疏直方图：桶上界（毫秒）→ 样本数。集群 master 合并 worker 报告时用于计算全局分位数；旧报告为空。
     */
    Map<Long, Long> histogram;

    @Builder
    public PerformanceJsonReportDuration(Long avg, Long min, Long max, Long p90, Long p95, Long p99,
                                         Map<Long, Long> histogram) {
        this.avg = Math.max(0L, avg == null ? 0L : avg);
        this.min = Math.max(0L, min == null ? 0L : min);
        this.max = Math.max(0L, max == null ? 0L : max);
        this.p90 = Math.max(0L, p90 == null ? 0L : p90);
        this.p95 = Math.max(0L, p95 == null ? 0L : p95);
        this.p99 = Math.max(0L, p99 == null ? 0L : p99);
        this.histogram = normalizeHistogram(histogram);
    }

    private static Map<Long, Long> normalizeHistogram(Map<Long, Long> histogram) {
        if (histogram == null || histogram.isEmpty()) {
            return Map.of();
        }
        TreeMap<Long, Long> result = new TreeMap<>();
        histogram.forEach((upperBound, count) -> {
            if (upperBound != null && upperBound >= 0 && count != null && count > 0) {
                result.merge(upperBound, count, Long::sum);
            }
        });
        return Collections.unmodifiableMap(result);
    }
}
