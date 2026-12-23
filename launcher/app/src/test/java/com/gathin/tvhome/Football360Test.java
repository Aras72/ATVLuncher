package com.gathin.tvhome;

import org.junit.Test;

import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.junit.Assert.assertEquals;

public class Football360Test {

    @Test
    public void timeTextUsesIranTimeAndPersianDigits() {
        long ms = LocalDateTime.of(2026, 12, 23, 16, 20)
                .atZone(ZoneId.of("Asia/Tehran")).toInstant().toEpochMilli();
        Football360.Match m = new Football360.Match("x", "y", ms, false);
        assertEquals("۱۶:۲۰", Football360.timeText(m));
    }
}
