package com.tamsen.rfidreport.service;

import org.junit.jupiter.api.Test;
import java.util.List;
import static com.tamsen.rfidreport.service.ReportDynamicTowerCalculator.*;
import static org.junit.jupiter.api.Assertions.*;

class ReportDynamicTowerCalculatorTest {
    private final List<Tower> towers = List.of(new Tower(1, "NORTH"), new Tower(2, "WEST-2"),
            new Tower(3, "EAST"));
    private Punch p(String employee, String tower, Integer second) {
        return new Punch(employee, "Synthetic", "NURSE", tower, second);
    }

    @Test void countsDistinctTowerBucketsAndRawSecondsAndZeroTower() {
        var result = calculate(List.of(p("E1", "NORTH", 0), p("E1", "NORTH", 10),
                p("E1", "WEST-2", 10), p("E1", "NORTH", 899), p("E1", "NORTH", 900),
                p("E1", "WEST-2", 900), p("E1", "", 901)), towers, d -> 15).get(0);
        assertEquals(2L, result.towerCounts().get(1L).longValue());
        assertEquals(2L, result.towerCounts().get(2L).longValue());
        assertEquals(0L, result.towerCounts().get(3L).longValue());
        assertEquals(4L, result.total());
        assertEquals(32L, result.expected());
        assertEquals(28L, result.missing());
        assertEquals(5L, result.raw());
    }

    @Test void wholeDayExpectedEqualsConfirmedTowerCountAndDoesNotMergeIds() {
        var rows = calculate(List.of(p("E1", "NORTH", 30), p("E1", "NORTH", 5000),
                p("E1", "WEST-2", 5000), p("E2", "NORTH", 30)), towers, d -> 1440);
        assertEquals(2, rows.size());
        assertEquals(3L, rows.get(0).expected());
        assertEquals(2L, rows.get(0).total());
        assertEquals(1L, rows.get(0).missing());
        assertEquals(2L, rows.get(0).raw());
    }

    @Test void refusesUnknownTowerAndAmbiguousEmployeeAndInvalidTime() {
        assertThrows(IllegalArgumentException.class, () -> calculate(List.of(p("E1", "north", 0)), towers, d -> 15));
        assertThrows(IllegalArgumentException.class, () -> calculate(List.of(p("E1", "NORTH", 0),
                p(" E1", "NORTH", 10)), towers, d -> 15));
        assertThrows(IllegalArgumentException.class, () -> calculate(List.of(p("E1", "NORTH", 86400)), towers, d -> 15));
        assertThrows(IllegalArgumentException.class, () -> calculate(List.of(p("E1", "NORTH", 0),
                new Punch("E1", "Synthetic", "DOCTOR", "NORTH", 10)), towers, d -> 15));
        assertThrows(IllegalArgumentException.class, () -> calculate(List.of(p("E1", "NORTH", 0)),
                List.of(new Tower(1, "NORTH"), new Tower(1, "WEST-2")), d -> 15));
    }
}
