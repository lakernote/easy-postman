package com.laker.postman.performance.core.runtime;

import lombok.Builder;
import lombok.Value;

@Value
@Builder
public class PerformanceRunError {
    String message;
    Throwable cause;
    /**
     * True when the run keeps going after this error (for example a single virtual-user iteration failed).
     */
    boolean recoverable;
    /**
     * 线程组排空超时被强制取消的在途请求数；大于 0 时表示这是排空超时事件。
     */
    String threadGroupName;
    int drainCancelledRequests;
    int drainWaitSeconds;
}
