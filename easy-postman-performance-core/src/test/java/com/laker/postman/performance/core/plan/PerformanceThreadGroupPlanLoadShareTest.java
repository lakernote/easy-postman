package com.laker.postman.performance.core.plan;

import com.laker.postman.performance.core.threadgroup.ThreadGroupData;
import org.testng.annotations.Test;

import java.util.List;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

public class PerformanceThreadGroupPlanLoadShareTest {

    @Test
    public void localSharesShouldSumToGlobalTargetAndStayWithinAssignment() {
        int[][] layouts = {{5}, {3, 2}, {1, 1, 1}, {4, 3, 3}, {34, 33, 33}, {1, 0, 1}};
        for (int[] counts : layouts) {
            int total = 0;
            for (int count : counts) {
                total += count;
            }
            ThreadGroupData global = stairs(1, total, 5);
            int offset = 0;
            PerformanceThreadGroupPlan[] plans = new PerformanceThreadGroupPlan[counts.length];
            for (int i = 0; i < counts.length; i++) {
                plans[i] = new PerformanceThreadGroupPlan("tg", global, null, List.of(), offset, global, counts[i], total);
                offset += counts[i];
            }
            for (int target = 0; target <= total + 2; target++) {
                int sum = 0;
                for (int i = 0; i < counts.length; i++) {
                    int local = plans[i].localTargetUsers(target);
                    assertTrue(local >= 0 && local <= counts[i]);
                    sum += local;
                }
                assertEquals(sum, Math.min(target, total));
            }
        }
    }

    @Test
    public void localShareShouldNeverDecreaseWhenGlobalTargetGrows() {
        ThreadGroupData global = stairs(1, 10, 1);
        PerformanceThreadGroupPlan plan = new PerformanceThreadGroupPlan("tg", global, null, List.of(), 3, global, 2, 10);
        int previous = 0;
        for (int target = 0; target <= 10; target++) {
            int local = plan.localTargetUsers(target);
            assertTrue(local >= previous, "share dropped at global target " + target);
            previous = local;
        }
        assertEquals(plan.localTargetUsers(3), 0);
        assertEquals(plan.localTargetUsers(4), 1);
        assertEquals(plan.localTargetUsers(10), 2);
    }

    @Test
    public void unpartitionedPlanShouldUseOwnCurve() {
        ThreadGroupData data = stairs(2, 10, 3);
        PerformanceThreadGroupPlan plan = new PerformanceThreadGroupPlan("tg", data, null, List.of(), 0);

        assertEquals(plan.localTargetUsers(7), 7);
        assertEquals(plan.getLoadCurve().stairsStep, 3);
    }

    private static ThreadGroupData stairs(int start, int end, int step) {
        ThreadGroupData data = new ThreadGroupData();
        data.threadMode = ThreadGroupData.ThreadMode.STAIRS;
        data.stairsStartThreads = start;
        data.stairsEndThreads = end;
        data.stairsStep = step;
        data.stairsHoldTime = 5;
        data.stairsDuration = 60;
        return data;
    }
}
