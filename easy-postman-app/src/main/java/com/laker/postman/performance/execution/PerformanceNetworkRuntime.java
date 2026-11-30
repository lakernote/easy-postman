package com.laker.postman.performance.execution;


import com.laker.postman.http.runtime.transport.HttpBaseClientProvider;
import com.laker.postman.http.runtime.transport.HttpCallTracker;
import com.laker.postman.http.runtime.transport.RealtimeConnectionHandle;
import com.laker.postman.http.runtime.transport.RealtimeWebSocketConnection;

import java.util.Set;

public interface PerformanceNetworkRuntime extends HttpCallTracker, HttpBaseClientProvider {
    default void beginRun() {
    }

    Set<RealtimeConnectionHandle> activeSseSources();

    Set<RealtimeWebSocketConnection> activeWebSockets();

    int activeHttpCallCount();

    int activeSseCount();

    int activeWebSocketCount();

    void cancelAll();

    /**
     * 只取消由这些线程发起的连接；默认实现不做处理。
     */
    default void cancelOwnedBy(java.util.Collection<Thread> owners) {
    }

    default void endRun() {
    }
}
