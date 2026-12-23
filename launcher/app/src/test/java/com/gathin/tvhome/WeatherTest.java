package com.gathin.tvhome;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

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

    @Test
    public void endpointUsesSelectedCityCoordinates() {
        assertEquals("https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=35.7440&lon=51.8740",
                Weather.endpoint(35.744, 51.874));
    }

    @Test
    public void placeLabelJoinsCityProvinceAndCountry() {
        assertEquals("تهران، استان تهران، ایران", Weather.placeLabel("تهران", "استان تهران", "ایران"));
        assertEquals("تهران، ایران", Weather.placeLabel("تهران", "", "ایران"));
        assertEquals("Tehran", Weather.placeLabel("Tehran", "", ""));
    }

    @Test
    public void defaultCityCanBeTypedInEitherScript() {
        assertTrue(Weather.isDefaultCityQuery("Pardis"));
        assertTrue(Weather.isDefaultCityQuery(" پردیس "));
        assertTrue(Weather.isDefaultCityQuery("پرديس"));
        assertTrue(!Weather.isDefaultCityQuery("Tehran"));
        assertTrue(!Weather.isDefaultCityQuery(""));
    }
}
