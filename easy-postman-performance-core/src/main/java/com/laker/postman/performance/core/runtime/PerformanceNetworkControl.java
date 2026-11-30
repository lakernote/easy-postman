package com.laker.postman.performance.core.runtime;

public interface PerformanceNetworkControl {
    PerformanceNetworkControl NOOP = new PerformanceNetworkControl() {
    };

    default int activeHttpCallCount() {
        return 0;
    }

    default int activeWebSocketCount() {
        return 0;
    }

    default int activeSseCount() {
        return 0;
    }

    default void cancelAll() {
    }

    /**
     * 只取消由这些线程发起的连接，用于单个线程组排空超时。
     */
    default void cancelOwnedBy(java.util.Collection<Thread> owners) {
    }
}
