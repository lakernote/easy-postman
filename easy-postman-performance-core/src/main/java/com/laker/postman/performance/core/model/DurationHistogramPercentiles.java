package com.laker.postman.performance.core.model;

import lombok.experimental.UtilityClass;

import java.util.Map;
import java.util.TreeMap;

/**
 * 基于稀疏直方图（桶上界毫秒 → 样本数）计算分位数；单机快照和集群合并共用同一算法。
 */
@UtilityClass
public class DurationHistogramPercentiles {

    public long percentile(Map<Long, Long> histogram, double percentile, long max) {
        if (histogram == null || histogram.isEmpty()) {
            return 0L;
        }
        Map<Long, Long> sorted = histogram instanceof TreeMap<Long, Long> ? histogram : new TreeMap<>(histogram);
        long total = 0L;
        for (Long count : sorted.values()) {
            total += Math.max(0L, count == null ? 0L : count);
        }
        if (total == 0L) {
            return 0L;
        }
        long target = Math.max(1L, (long) Math.ceil(total * percentile));
        long seen = 0L;
        for (Map.Entry<Long, Long> entry : sorted.entrySet()) {
            seen += Math.max(0L, entry.getValue() == null ? 0L : entry.getValue());
            if (seen >= target) {
                return max > 0 ? Math.min(entry.getKey(), max) : entry.getKey();
            }
        }
        return max;
    }
}
