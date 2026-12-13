package com.glass.headunit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import org.junit.Test;

public class RadioLogosTest {

    @Test
    public void bigPicturesAreShrunkByPowersOfTwoUntilUnderTheLimit() {
        assertEquals(1, RadioLogos.sampleSize(200, 200, 256));
        assertEquals(1, RadioLogos.sampleSize(256, 256, 256));
        assertEquals(2, RadioLogos.sampleSize(600, 300, 256));
        assertEquals(4, RadioLogos.sampleSize(1200, 1200, 256));
        assertEquals(1, RadioLogos.sampleSize(0, 0, 256));
    }

    @Test
    public void eachAddressHasItsOwnStableFileName() {
        assertEquals(RadioLogos.fileName("https://a.example/x.png"), RadioLogos.fileName("https://a.example/x.png"));
        assertNotEquals(RadioLogos.fileName("https://a.example/x.png"), RadioLogos.fileName("https://a.example/y.png"));
        assertEquals(40, RadioLogos.fileName("https://a.example/x.png").length());
    }
}
