package com.laker.postman.performance.core.threadgroup;

public record SpikePhaseDurations(int rampUpSeconds, int holdSeconds, int rampDownSeconds) {

    /**
     * 尖刺阶段时长：各阶段之和不超过总时长时按用户配置的秒数执行，剩余时间保持最小并发；
     * 超过总时长时按比例压缩。运行时和 GUI 预览共用这一个函数，保证两者曲线一致。
     */
    public static SpikePhaseDurations resolve(int rampUpTime, int holdTime, int rampDownTime, int totalTime) {
        int safeTotalTime = Math.max(1, totalTime);
        int[] weights = {
                Math.max(0, rampUpTime),
                Math.max(0, holdTime),
                Math.max(0, rampDownTime)
        };
        int positivePhaseCount = 0;
        long totalWeight = 0L;
        for (int weight : weights) {
            if (weight > 0) {
                positivePhaseCount++;
                totalWeight += weight;
            }
        }
        if (positivePhaseCount == 0) {
            return new SpikePhaseDurations(0, 0, safeTotalTime);
        }
        if (totalWeight <= safeTotalTime) {
            return new SpikePhaseDurations(weights[0], weights[1], weights[2]);
        }

        int[] seconds = new int[weights.length];
        if (safeTotalTime < positivePhaseCount) {
            for (int i = 0; i < safeTotalTime; i++) {
                seconds[largestUnassignedWeightIndex(weights, seconds)] = 1;
            }
            return new SpikePhaseDurations(seconds[0], seconds[1], seconds[2]);
        }

        int remainingSeconds = safeTotalTime;
        for (int i = 0; i < weights.length; i++) {
            if (weights[i] > 0) {
                seconds[i] = 1;
                remainingSeconds--;
            }
        }
        if (remainingSeconds <= 0) {
            return new SpikePhaseDurations(seconds[0], seconds[1], seconds[2]);
        }

        long[] remainders = new long[weights.length];
        int assignedSeconds = 0;
        for (int i = 0; i < weights.length; i++) {
            if (weights[i] <= 0) {
                continue;
            }
            long scaledSeconds = (long) remainingSeconds * weights[i];
            int wholeSeconds = (int) (scaledSeconds / totalWeight);
            seconds[i] += wholeSeconds;
            assignedSeconds += wholeSeconds;
            remainders[i] = scaledSeconds % totalWeight;
        }
        while (assignedSeconds < remainingSeconds) {
            int index = largestRemainderIndex(remainders, weights);
            seconds[index]++;
            remainders[index] = -1L;
            assignedSeconds++;
        }
        return new SpikePhaseDurations(seconds[0], seconds[1], seconds[2]);
    }

    /**
     * 第 elapsedSeconds 秒的全局目标并发；调度器从 t=0 开始逐秒调用，预览曲线的拐点与之一致。
     */
    public int targetThreadsAt(long elapsedSeconds, int minThreads, int maxThreads) {
        if (rampUpSeconds > 0 && elapsedSeconds < rampUpSeconds) {
            double progress = (double) elapsedSeconds / rampUpSeconds;
            return minThreads + (int) (progress * (maxThreads - minThreads));
        }
        if (holdSeconds > 0 && elapsedSeconds < (long) rampUpSeconds + holdSeconds) {
            return maxThreads;
        }
        double progress = rampDownSeconds <= 0
                ? 1.0
                : (double) (elapsedSeconds - rampUpSeconds - holdSeconds) / rampDownSeconds;
        return Math.max(minThreads, maxThreads - (int) (progress * (maxThreads - minThreads)));
    }

    private static int largestUnassignedWeightIndex(int[] weights, int[] seconds) {
        int selectedIndex = 0;
        int selectedWeight = Integer.MIN_VALUE;
        for (int i = 0; i < weights.length; i++) {
            if (seconds[i] == 0 && weights[i] > selectedWeight) {
                selectedIndex = i;
                selectedWeight = weights[i];
            }
        }
        return selectedIndex;
    }

    private static int largestRemainderIndex(long[] remainders, int[] weights) {
        int selectedIndex = 0;
        long selectedRemainder = Long.MIN_VALUE;
        int selectedWeight = Integer.MIN_VALUE;
        for (int i = 0; i < remainders.length; i++) {
            if (weights[i] <= 0) {
                continue;
            }
            if (remainders[i] > selectedRemainder
                    || remainders[i] == selectedRemainder && weights[i] > selectedWeight) {
                selectedIndex = i;
                selectedRemainder = remainders[i];
                selectedWeight = weights[i];
            }
        }
        return selectedIndex;
    }
}
