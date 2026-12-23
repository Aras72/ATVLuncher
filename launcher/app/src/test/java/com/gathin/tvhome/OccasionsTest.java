package com.gathin.tvhome;

import org.junit.Test;

import java.time.LocalDate;

import static org.junit.Assert.assertEquals;

public class OccasionsTest {

    @Test
    public void nearestAncientJalaliAndWorldOccasionsAreShown() {
        // 2 Dey 1405 / 23 December 2026: ancient Deygan is 6 days away, Registration Day 1 day, Christmas 2 days.
        assertEquals("باستانی: دیگان · ۶ روز دیگر\nجلالی: روز ثبت احوال · ۱ روز دیگر\nجهانی: کریسمس · ۲ روز دیگر",
                Occasions.line(LocalDate.of(2026, 12, 23)));
        assertEquals("باستانی: امروز شب یلدا\nجلالی: روز ثبت احوال · ۳ روز دیگر\nجهانی: کریسمس · ۴ روز دیگر",
                Occasions.line(LocalDate.of(2026, 12, 21)));
        assertEquals("باستانی: امروز نوروز\nجلالی: زادروز زرتشت، روز امید · ۵ روز دیگر\nجهانی: امروز روز جهانی شعر، روز جهانی جنگل‌ها",
                Occasions.line(LocalDate.of(2026, 3, 21)));
        assertEquals("باستانی: اردیبهشتگان، روز بزرگداشت شیخ بهایی · ۱ روز دیگر\nجلالی: امروز جشن گیاه‌آوری، روز زمین پاک\nجهانی: امروز روز زمین",
                Occasions.line(LocalDate.of(2026, 4, 22)));
        assertEquals("باستانی: سپندارمذگان، روز بزرگداشت زمین و بانوان · ۱۳ روز دیگر\nجلالی: امروز پیروزی انقلاب اسلامی\nجهانی: امروز روز جهانی زنان و دختران در علم",
                Occasions.line(LocalDate.of(2027, 2, 11)));
    }
}
