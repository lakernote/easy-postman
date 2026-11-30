package com.laker.postman.performance.core.plan;

import com.laker.postman.performance.core.config.CsvDataSetData;
import com.laker.postman.performance.core.threadgroup.ThreadGroupData;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

public final class PerformanceThreadGroupPlan {
    private final String name;
    private final ThreadGroupData threadGroupData;
    private final CsvDataSetData csvDataSetData;
    private final List<PerformancePlanElement> elements;
    private final int virtualUserIndexOffset;
    /** 分布式分片时的全局负载曲线；为空表示未分片，按本线程组参数执行。 */
    private final ThreadGroupData globalLoadCurve;
    private final int assignedVirtualUsers;
    private final int globalVirtualUsers;

    public PerformanceThreadGroupPlan(String name,
                                      ThreadGroupData threadGroupData,
                                      List<PerformancePlanElement> elements) {
        this(name, threadGroupData, null, elements);
    }

    public PerformanceThreadGroupPlan(String name,
                                      ThreadGroupData threadGroupData,
                                      CsvDataSetData csvDataSetData,
                                      List<PerformancePlanElement> elements) {
        this(name, threadGroupData, csvDataSetData, elements, 0);
    }

    public PerformanceThreadGroupPlan(String name,
                                      ThreadGroupData threadGroupData,
                                      CsvDataSetData csvDataSetData,
                                      List<PerformancePlanElement> elements,
                                      int virtualUserIndexOffset) {
        this(name, threadGroupData, csvDataSetData, elements, virtualUserIndexOffset, null, 0, 0);
    }

    /**
     * @param globalLoadCurve      全局线程组参数（未缩放），运行时按它计算全局目标并发
     * @param assignedVirtualUsers 本 worker 分到的虚拟用户数
     * @param globalVirtualUsers   全局最大虚拟用户数
     */
    public PerformanceThreadGroupPlan(String name,
                                      ThreadGroupData threadGroupData,
                                      CsvDataSetData csvDataSetData,
                                      List<PerformancePlanElement> elements,
                                      int virtualUserIndexOffset,
                                      ThreadGroupData globalLoadCurve,
                                      int assignedVirtualUsers,
                                      int globalVirtualUsers) {
        this.name = name;
        this.threadGroupData = PerformancePlanCoreDataCopies.copyThreadGroupData(threadGroupData);
        if (this.threadGroupData != null) {
            this.threadGroupData.normalize();
        }
        this.csvDataSetData = PerformancePlanCoreDataCopies.copyCsvDataSetData(csvDataSetData);
        this.elements = Collections.unmodifiableList(new ArrayList<>(elements == null ? List.of() : elements));
        this.virtualUserIndexOffset = Math.max(0, virtualUserIndexOffset);
        boolean partitioned = globalLoadCurve != null && globalVirtualUsers > 0;
        this.globalLoadCurve = partitioned ? PerformancePlanCoreDataCopies.copyThreadGroupData(globalLoadCurve) : null;
        if (this.globalLoadCurve != null) {
            this.globalLoadCurve.normalize();
        }
        this.assignedVirtualUsers = partitioned ? Math.max(0, assignedVirtualUsers) : 0;
        this.globalVirtualUsers = partitioned ? globalVirtualUsers : 0;
    }

    /**
     * 运行时用来计算目标并发的曲线：分片时返回全局曲线，否则返回本线程组参数。
     */
    public ThreadGroupData getLoadCurve() {
        return globalLoadCurve == null ? getThreadGroupData() : PerformancePlanCoreDataCopies.copyThreadGroupData(globalLoadCurve);
    }

    /**
     * 把全局目标并发换算成本 worker 应承担的并发：全局活跃用户恒为编号 [0, G)，与单机启动顺序一致，
     * 本 worker 承担其中落在 [offset, offset + assigned) 的部分。结果随 G 单调不减（递增/阶梯模式只加不减线程），
     * 所有 worker 之和恰好等于 G，单台不超过分到的用户数。
     */
    public int localTargetUsers(int globalTarget) {
        if (globalLoadCurve == null) {
            return globalTarget;
        }
        int target = Math.max(0, Math.min(globalTarget, globalVirtualUsers));
        return Math.max(0, Math.min(assignedVirtualUsers, target - virtualUserIndexOffset));
    }

    public String getName() {
        return name;
    }

    public ThreadGroupData getThreadGroupData() {
        return PerformancePlanCoreDataCopies.copyThreadGroupData(threadGroupData);
    }

    public CsvDataSetData getCsvDataSetData() {
        return PerformancePlanCoreDataCopies.copyCsvDataSetData(csvDataSetData);
    }

    public Map<String, String> csvRowForVirtualUser(int virtualUserIndex) {
        // 分布式执行时 virtualUserIndexOffset 表示 worker 分到的全局用户起点，CSV 行也按这个全局编号绑定。
        return csvDataSetData == null ? null : csvDataSetData.rowForVirtualUser(virtualUserIndexOffset + virtualUserIndex);
    }

    public List<PerformancePlanElement> getElements() {
        return elements;
    }

    public int getVirtualUserIndexOffset() {
        return virtualUserIndexOffset;
    }

    /**
     * 替换执行元素，保留分片参数（offset、全局曲线、分到的用户数）。
     */
    public PerformanceThreadGroupPlan withElements(List<PerformancePlanElement> newElements) {
        return new PerformanceThreadGroupPlan(name, threadGroupData, csvDataSetData, newElements,
                virtualUserIndexOffset, globalLoadCurve, assignedVirtualUsers, globalVirtualUsers);
    }
}
