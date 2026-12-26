package com.laker.postman.panel.performance.result;

import org.jfree.chart.axis.DateAxis;
import org.jfree.data.Range;

/**
 * Time axis whose tick unit follows every range change, including mouse zoom.
 * <p>
 * JFreeChart lays out one tick per unit across the whole range without an upper limit, so a fixed unit
 * combined with zooming out creates enough ticks to freeze the UI and exhaust the heap.
 */
class PerformanceTrendDateAxis extends DateAxis {

    PerformanceTrendDateAxis(String label) {
        super(label);
    }

    @Override
    public void setRange(Range range, boolean turnOffAutoRange, boolean notify) {
        Range limited = PerformanceTrendAxisConfigurer.limitTimeRange(range);
        // Update the unit before the range notifies listeners, so no repaint sees a wide range with a fine unit.
        setTickUnit(PerformanceTrendAxisConfigurer.selectTimeTickUnit((long) limited.getLength()), false, false);
        super.setRange(limited, turnOffAutoRange, notify);
    }
}
