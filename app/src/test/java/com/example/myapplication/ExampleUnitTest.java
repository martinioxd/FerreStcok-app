package com.example.myapplication;

import com.example.myapplication.util.InventoryNumberUtils;

import org.junit.Test;

import static org.junit.Assert.*;

/**
 * Example local unit test, which will execute on the development machine (host).
 *
 * @see <a href="http://d.android.com/tools/testing">Testing documentation</a>
 */
public class ExampleUnitTest {
    @Test
    public void addition_isCorrect() {
        assertEquals(4, 2 + 2);
    }

    @Test
    public void positiveQuantityRejectsInvalidValues() {
        assertEquals(Integer.valueOf(12), InventoryNumberUtils.parsePositiveQuantity("12"));
        assertNull(InventoryNumberUtils.parsePositiveQuantity("0"));
        assertNull(InventoryNumberUtils.parsePositiveQuantity("-3"));
        assertNull(InventoryNumberUtils.parsePositiveQuantity("999999999999"));
        assertNull(InventoryNumberUtils.parsePositiveQuantity(""));
    }

    @Test
    public void stockAllowsZeroButRejectsNegativeValues() {
        assertEquals(Integer.valueOf(0), InventoryNumberUtils.parseNonNegativeStock("0"));
        assertEquals(Integer.valueOf(25), InventoryNumberUtils.parseNonNegativeStock("25"));
        assertNull(InventoryNumberUtils.parseNonNegativeStock("-1"));
        assertNull(InventoryNumberUtils.parseNonNegativeStock("999999999999"));
    }
}