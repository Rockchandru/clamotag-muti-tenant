package com.tamsen.rfidreport.service;

import java.util.List;
import static com.tamsen.rfidreport.service.ReportDynamicTowerCalculator.*;

/** Standalone synthetic fixture; run under Java 17+ with the real calculator. */
public class ReportDynamicTowerCalculatorFixture {
    private static void check(boolean pass) { if (!pass) throw new AssertionError("fixture failed"); }
    private static Punch p(String employee, String tower, int second) {
        return new Punch(employee, "Synthetic", "NURSE", tower, second);
    }
    private static void rejects(Runnable run) {
        try { run.run(); throw new AssertionError("expected rejection"); }
        catch (IllegalArgumentException expected) { /* pass */ }
    }
    public static void main(String[] args) {
        var towers = List.of(new Tower(1, "NORTH"), new Tower(2, "WEST-2"), new Tower(3, "EAST"));
        var row = calculate(List.of(p("E1", "NORTH", 0), p("E1", "NORTH", 10),
                p("E1", "WEST-2", 10), p("E1", "NORTH", 899), p("E1", "NORTH", 900),
                p("E1", "WEST-2", 900), p("E1", "", 901)), towers, d -> 15).get(0);
        check(row.towerCounts().get(1L) == 2 && row.towerCounts().get(2L) == 2
                && row.towerCounts().get(3L) == 0 && row.total() == 4
                && row.expected() == 32 && row.raw() == 5 && row.missing() == 28);
        var perDay = calculate(List.of(p("E1", "NORTH", 0), p("E1", "NORTH", 5000),
                p("E1", "WEST-2", 5000), p("E2", "NORTH", 0)), towers, d -> 1440);
        check(perDay.size() == 2 && perDay.get(0).expected() == 3
                && perDay.get(0).total() == 2 && perDay.get(0).raw() == 2);
        rejects(() -> calculate(List.of(p("E1", "north", 0)), towers, d -> 15));
        rejects(() -> calculate(List.of(p("E1", "NORTH", 0), p(" E1", "NORTH", 10)), towers, d -> 15));
        rejects(() -> calculate(List.of(p("E1", "NORTH", 86400)), towers, d -> 15));
        rejects(() -> calculate(List.of(p("E1", "NORTH", 0),
                new Punch("E1", "Synthetic", "DOCTOR", "NORTH", 10)), towers, d -> 15));
        rejects(() -> calculate(List.of(p("E1", "NORTH", 0)),
                List.of(new Tower(1, "NORTH"), new Tower(1, "WEST-2")), d -> 15));
        System.out.println("PASS dynamic tower calculator: arbitrary IDs/labels, zero count, bucket/raw dedup, daily expectation, identity and invalid source rejection.");
    }
}
