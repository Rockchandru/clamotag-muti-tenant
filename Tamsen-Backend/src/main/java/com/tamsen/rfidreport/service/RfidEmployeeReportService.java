package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.dto.RfidConsolidatedRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class RfidEmployeeReportService {

    private static final Logger logger = LoggerFactory.getLogger(RfidEmployeeReportService.class);

    private final JdbcTemplate jdbcTemplate;

    @Value("${rfid.employee.roomsPerLine:5}")
    private int roomsPerLine;

    public RfidEmployeeReportService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    // ---------- result classes ----------
    public static class Swipe {
        public LocalDate date;
        public LocalTime time;
        public String location = "";
        public String tower = "";
        public String floor = "";
        public String room = "";
        public String placeType = "";
    }

    public static class LocationSummary {
        public String location = "";
        public String towers = "";
        public String rooms = "";
        public int roomCount;
        public long swipes;
        public long punches;
        public LocalDateTime first;
        public LocalDateTime last;
    }

    public static class Result {
        public String employeeNo = "";
        public String name = "";
        public String designation = "";
        public LocalDate from;
        public LocalDate to;
        public List<Swipe> swipes = new ArrayList<>();
        public List<LocationSummary> summaries = new ArrayList<>();
        public long totalSwipes;
        public long totalPunches;

        public boolean isEmpty() { return swipes.isEmpty(); }
    }

    // ---------- build ----------
    public Result build(String employeeNo, LocalDate from, LocalDate to, String clientCode) {

        if (to.isBefore(from)) { LocalDate t = from; from = to; to = t; }
        if (ChronoUnit.DAYS.between(from, to) > 31) to = from.plusDays(31);

        Result res = new Result();
        res.employeeNo = employeeNo == null ? "" : employeeNo.trim();
        res.from = from;
        res.to = to;
        if (res.employeeNo.isEmpty()) return res;

        String sql =
                "SELECT e.date AS d, e.time_from_device AS t, " +
                        "       UPPER(TRIM(e.location)) AS loc, TRIM(e.tower) AS tower, " +
                        "       TRIM(e.floor_number) AS floor, TRIM(e.place_type) AS placeType, " +
                        "       COALESCE(NULLIF(TRIM(e.room_number), ''), NULLIF(TRIM(e.location), '')) AS room, " +
                        "       TRIM(e.name) AS name, TRIM(e.designation) AS dept " +
                        "FROM Main e " +
                        "WHERE e.employee_no = ? " +
                        "  AND e.date BETWEEN ? AND ? " +
                        "  AND (? IS NULL OR ? = '' OR e.client_code = ?) " +
                        "ORDER BY loc, e.date, e.time_from_device";

        List<Map<String, Object>> raw;
        try {
            raw = jdbcTemplate.queryForList(sql,
                    res.employeeNo, from.toString(), to.toString(),
                    clientCode, clientCode, clientCode);
        } catch (Exception ex) {
            logger.error("❌ RFID employee report query failed: {}", ex.getMessage(), ex);
            return res;
        }

        Map<String, LocationSummary> locs = new TreeMap<>();
        Map<String, TreeSet<String>> locRooms = new HashMap<>();
        Map<String, TreeSet<String>> locTowers = new HashMap<>();
        Map<String, List<LocalDateTime>> pairBuckets = new HashMap<>();

        for (Map<String, Object> r : raw) {
            LocalDate d = toDate(r.get("d"));
            LocalTime t = toTime(r.get("t"));
            if (d == null || t == null) continue;

            String loc = str(r.get("loc"));
            if (loc.isBlank()) loc = "UNKNOWN";
            String room = str(r.get("room"));
            if (room.isBlank()) room = "UNKNOWN";
            String tower = str(r.get("tower"));

            if (res.name.isBlank()) res.name = str(r.get("name"));
            if (res.designation.isBlank()) res.designation = str(r.get("dept"));

            Swipe s = new Swipe();
            s.date = d;
            s.time = t;
            s.location = loc;
            s.tower = tower;
            s.floor = str(r.get("floor"));
            s.room = room;
            s.placeType = str(r.get("placeType"));
            res.swipes.add(s);

            LocalDateTime ts = LocalDateTime.of(d, t);
            LocationSummary ls = locs.computeIfAbsent(loc, k -> {
                LocationSummary x = new LocationSummary();
                x.location = k;
                return x;
            });
            ls.swipes++;
            if (ls.first == null || ts.isBefore(ls.first)) ls.first = ts;
            if (ls.last == null || ts.isAfter(ls.last)) ls.last = ts;

            locRooms.computeIfAbsent(loc, k -> new TreeSet<>()).add(room);
            if (!tower.isBlank()) locTowers.computeIfAbsent(loc, k -> new TreeSet<>()).add(tower);

            pairBuckets.computeIfAbsent(loc + "\u0000" + d + "\u0000" + room, k -> new ArrayList<>()).add(ts);
        }

        // In/Out pairs per location + day + room (same sequential pairing as the room PDF)
        for (Map.Entry<String, List<LocalDateTime>> en : pairBuckets.entrySet()) {
            String loc = en.getKey().split("\u0000", 3)[0];
            List<LocalDateTime> times = new ArrayList<>(new TreeSet<>(en.getValue()));
            long pairs = 0;
            for (int i = 0; i + 1 < times.size(); i += 2) {
                long secs = Duration.between(times.get(i), times.get(i + 1)).getSeconds();
                if (secs > 0 && secs <= 12 * 3600) pairs++;
            }
            LocationSummary ls = locs.get(loc);
            if (ls != null) ls.punches += pairs;
        }

        final int perLine = Math.max(1, roomsPerLine);
        for (LocationSummary ls : locs.values()) {
            TreeSet<String> rooms = locRooms.getOrDefault(ls.location, new TreeSet<>());
            ls.roomCount = rooms.size();
            ls.rooms = RfidConsolidatedRow.formatRooms(rooms, perLine);
            ls.towers = String.join(", ", locTowers.getOrDefault(ls.location, new TreeSet<>()));
            res.totalSwipes += ls.swipes;
            res.totalPunches += ls.punches;
        }
        res.summaries = new ArrayList<>(locs.values());

        res.swipes.sort(Comparator.comparing((Swipe s) -> s.location)
                .thenComparing(s -> s.date)
                .thenComparing(s -> s.time));

        logger.info("✅ RFID employee report built: emp={} swipes={} locations={} {} to {}",
                res.employeeNo, res.totalSwipes, res.summaries.size(), from, to);
        return res;
    }

    // ---------- helpers ----------
    private LocalDate toDate(Object d) {
        try {
            if (d instanceof java.sql.Date) return ((java.sql.Date) d).toLocalDate();
            if (d instanceof java.sql.Timestamp) return ((java.sql.Timestamp) d).toLocalDateTime().toLocalDate();
            return LocalDate.parse(d.toString().substring(0, 10));
        } catch (Exception ex) {
            return null;
        }
    }

    private LocalTime toTime(Object t) {
        try {
            if (t instanceof java.sql.Time) return ((java.sql.Time) t).toLocalTime();
            if (t instanceof java.sql.Timestamp) return ((java.sql.Timestamp) t).toLocalDateTime().toLocalTime();
            return LocalTime.parse(t.toString());
        } catch (Exception ex) {
            return null;
        }
    }

    private String str(Object o) { return o == null ? "" : o.toString().trim(); }
}