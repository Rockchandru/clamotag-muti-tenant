package com.tamsen.rfidreport.service;

import java.util.*;
import java.util.function.ToLongFunction;

/** Report-only daily calculator. No persistence, normalization of tower identity or mail dependency. */
public final class ReportDynamicTowerCalculator {
    private ReportDynamicTowerCalculator() {}

    public record Tower(long id, String label) {}
    public record Punch(String employeeId, String name, String designation, String tower, Integer second) {}
    public record Employee(String employeeId, String name, String designation,
                           Map<Long, Long> towerCounts, long total, long expected, long missing, long raw) {}

    static final int MAX_TOWERS = 100;

    private static final class Accumulator {
        final String sourceEmployee;
        String name;
        String designation;
        final Set<Integer> raw = new HashSet<>();
        final Map<Long, Set<Integer>> seconds = new HashMap<>();
        Accumulator(String sourceEmployee) { this.sourceEmployee = sourceEmployee; }
    }

    public static List<Employee> calculate(List<Punch> punches, List<Tower> towers,
                                           ToLongFunction<String> intervalMinutes) {
        if (towers.isEmpty() || towers.size() > MAX_TOWERS)
            throw new IllegalArgumentException("Confirm between 1 and 100 historical tower identities.");
        Map<String, Long> byLabel = new LinkedHashMap<>();
        Set<Long> ids = new HashSet<>();
        for (Tower tower : towers) {
            if (tower.id() <= 0 || tower.label() == null || tower.label().isBlank()
                    || !ids.add(tower.id()) || byLabel.putIfAbsent(tower.label(), tower.id()) != null)
                throw new IllegalArgumentException("Tower configuration is ambiguous.");
        }
        Map<String, Accumulator> employees = new TreeMap<>();
        for (Punch p : punches) {
            if (p.employeeId() == null || p.employeeId().isBlank()) continue;
            String id = p.employeeId().trim();
            Accumulator acc = employees.computeIfAbsent(id, key -> new Accumulator(p.employeeId()));
            if (!acc.sourceEmployee.equals(p.employeeId()))
                throw new IllegalArgumentException("Multiple raw employee spellings share an identifier.");
            acc.name = consistent(acc.name, p.name());
            acc.designation = consistent(acc.designation, p.designation());
            if (p.second() == null || p.second() < 0 || p.second() >= 86400)
                throw new IllegalArgumentException("An employee has an invalid actual device time.");
            acc.raw.add(p.second());
            // Blank tower is an unassigned punch: raw count only. Never map an
            // arbitrary nonblank label to a suffix/prefix or invent a tower.
            if (p.tower() == null || p.tower().isBlank()) continue;
            Long towerId = byLabel.get(p.tower());
            if (towerId == null)
                throw new IllegalArgumentException("An observed tower does not match the confirmed tower set.");
            acc.seconds.computeIfAbsent(towerId, key -> new HashSet<>()).add(p.second());
        }
        List<Employee> result = new ArrayList<>();
        for (var entry : employees.entrySet()) {
            Accumulator acc = entry.getValue();
            if (acc.name == null || acc.designation == null)
                throw new IllegalArgumentException("An employee identity or designation is incomplete.");
            long minutes = intervalMinutes.applyAsLong(acc.designation);
            if (minutes < 1 || minutes > 1440)
                throw new IllegalArgumentException("Invalid designation interval.");
            Map<Long, Long> counts = new LinkedHashMap<>();
            long total = 0;
            for (Tower tower : towers) {
                Set<Long> buckets = new HashSet<>();
                for (int second : acc.seconds.getOrDefault(tower.id(), Set.of()))
                    buckets.add((second / 60L) / minutes);
                long count = buckets.size();
                counts.put(tower.id(), count);
                total += count;
            }
            long expected = minutes >= 1440 ? towers.size() : 480 / minutes;
            result.add(new Employee(entry.getKey(), acc.name, acc.designation,
                    Collections.unmodifiableMap(counts), total, expected, Math.max(expected - total, 0), acc.raw.size()));
        }
        return List.copyOf(result);
    }

    private static String consistent(String previous, String supplied) {
        if (supplied == null || supplied.isBlank()) return previous;
        String value = supplied.trim();
        if (previous != null && !previous.equals(value))
            throw new IllegalArgumentException("Conflicting employee name or designation in the same day.");
        return value;
    }
}
