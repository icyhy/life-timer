package org.lifetimer.app;

import java.math.BigDecimal;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class ExpressionTest {
    final Map<String,BigDecimal> vars=Collections.singletonMap("天数",new BigDecimal("153"));
    @Test public void presets() {
        assertEquals("21",Expression.calculate("2 × 12 - 3",vars));
        assertEquals("21",Expression.calculate("floor(天数 ÷ 7)",vars));
        assertEquals("22",Expression.calculate("ceil(天数 ÷ 7)",vars));
        assertEquals("0.5",Expression.calculate("max(0, min(2, 1)) / 2",vars));
    }
    @Test public void rejectInvalidInput() {
        for(String value:new String[]{"1/0","exit(0)","2 +", "天数.abc","3 2","未知","(".repeat(25)+"1"+")".repeat(25)}) {
            assertThrows(IllegalArgumentException.class,()->Expression.calculate(value,vars));
        }
    }
}
