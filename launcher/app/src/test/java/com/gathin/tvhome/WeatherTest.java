package com.gathin.tvhome;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class WeatherTest {

    @Test
    public void lineUsesPersianDigitsAndTheCondition() {
        assertEquals("پردیس ۸° · نیمه‌ابری", Weather.line("پردیس", 8.2, "partlycloudy_day"));
        assertEquals("پردیس −۳° · برفی", Weather.line("پردیس", -2.6, "snow"));
    }

    @Test
    public void unknownSymbolIsStillReadable() {
        assertEquals("نامعلوم", Weather.describe("something_else"));
    }
}
