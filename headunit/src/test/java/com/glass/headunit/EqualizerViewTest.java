package com.glass.headunit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class EqualizerViewTest {
    @Test public void stillBarsWhenNotMoving() {
        for (int i = 0; i < 3; i++) assertEquals(0.55f, EqualizerView.level(i, 12345, false), 0f);
    }

    @Test public void barsStayInRangeAndMove() {
        boolean moved = false;
        float first = EqualizerView.level(0, 0, true);
        for (long t = 0; t < 5000; t += 37) for (int i = 0; i < 3; i++) {
            float v = EqualizerView.level(i, t, true);
            assertTrue(v >= 0.25f - 1e-4 && v <= 1f + 1e-4);
            if (Math.abs(v - first) > 0.1f) moved = true;
        }
        assertTrue(moved);
    }
}
