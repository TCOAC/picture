package com.example.picturebackend.controller;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static com.example.picturebackend.controller.SpaceAnalyzeController.periodOf;

class PeriodTest {
    @Test void groupsByCalendarMonthAndIsoWeekYear() {
        LocalDate first = LocalDate.of(2021, 1, 1);
        assertEquals("2021-01-01", periodOf(first, "day"));
        assertEquals("2021-01", periodOf(first.plusDays(30), "month"));
        assertEquals("2020-W53", periodOf(first, "week"));
        assertEquals("2021-W01", periodOf(first.plusDays(3), "week"));
    }
}
