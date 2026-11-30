package com.laker.postman.performance.plan;

/**
 * 压测计划序列化后超过存储上限，原文件保持不变。
 */
public class PerformancePlanTooLargeException extends IllegalStateException {
    public PerformancePlanTooLargeException(String message) {
        super(message);
    }
}
