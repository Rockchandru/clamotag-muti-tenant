/*package com.tamsen.rfidreporttest.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.tamsen.rfidreport.model.EmployeeFloorSummary;
import com.tamsen.rfidreport.repository.EmployeeSwipeRepository;
import com.tamsen.rfidreport.service.SummaryService;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SummaryServiceTest {

    @Mock
    EmployeeSwipeRepository repository;

    @InjectMocks
    SummaryService service;

    @BeforeEach
    void setUp() {
        // Inject tower CSV properties used by init()
        ReflectionTestUtils.setField(service, "mvlTowers", "A,B,C");
        ReflectionTestUtils.setField(service, "coimbatoreTowers", "A,B,C,D");
        ReflectionTestUtils.setField(service, "kochiTowers", "A,B");
        ReflectionTestUtils.setField(service, "pallavaramTowers", "A,B,C,D,E");
        ReflectionTestUtils.setField(service, "neelankaraiTowers", "A,B,C");
        ReflectionTestUtils.setField(service, "perungudiTowers", "A,B");
        ReflectionTestUtils.setField(service, "arumbakkamTowers", "A,B,C");
        ReflectionTestUtils.setField(service, "whitefieldTowers", "A,B,C");
        ReflectionTestUtils.setField(service, "KSV", "A,B");
        ReflectionTestUtils.setField(service, "hyderabadTowers", "A,B,C");

        // default shift start hour (matches @Value default in service)
        ReflectionTestUtils.setField(service, "defaultShiftStartHour", 6);

        // initialize locationTowers map
        service.init();
    }

    @Test
    void csvToList_returnsDefaultsAndParsesCsv() {
        // csvToList is a private method in SummaryService; invoke via ReflectionTestUtils
        @SuppressWarnings("unchecked")
        List<String> defaults = (List<String>) ReflectionTestUtils.invokeMethod(service, "csvToList", (String) null);
        assertNotNull(defaults);
        assertEquals(5, defaults.size()); // default A..E

        @SuppressWarnings("unchecked")
        List<String> parsed = (List<String>) ReflectionTestUtils.invokeMethod(service, "csvToList", " tower-1 , Tower-2, tower-3 ");
        assertEquals(Arrays.asList("TOWER-1","TOWER-2","TOWER-3"), parsed);
    }

    @Test
    void normalizeDesignation_and_normalizeTower_behaviour() {
        // normalizeDesignation and normalizeTower are private; invoke via ReflectionTestUtils
        String nd1 = (String) ReflectionTestUtils.invokeMethod(service, "normalizeDesignation", (String) null);
        assertEquals("UNKNOWN", nd1);

        String nd2 = (String) ReflectionTestUtils.invokeMethod(service, "normalizeDesignation", "Staff-Nurse");
        assertEquals("STAFF NURSE", nd2);

        String nd3 = (String) ReflectionTestUtils.invokeMethod(service, "normalizeDesignation", "  senior   staff-nurse ");
        assertEquals("SENIOR STAFF NURSE", nd3);

        String nd4 = (String) ReflectionTestUtils.invokeMethod(service, "normalizeDesignation", "caretaker-intern");
        assertEquals("CARETAKER INTERN", nd4);

        String nt1 = (String) ReflectionTestUtils.invokeMethod(service, "normalizeTower", "Tower-A");
        assertEquals("A", nt1);

        String nt2 = (String) ReflectionTestUtils.invokeMethod(service, "normalizeTower", "TWR B");
        assertEquals("B", nt2);

        String nt3 = (String) ReflectionTestUtils.invokeMethod(service, "normalizeTower", "C");
        assertEquals("C", nt3);

        String nt4 = (String) ReflectionTestUtils.invokeMethod(service, "normalizeTower", (String) null);
        assertEquals("UNKNOWN", nt4);

        String nt5 = (String) ReflectionTestUtils.invokeMethod(service, "normalizeTower", "12");
        assertEquals("12", nt5);

        String nt6 = (String) ReflectionTestUtils.invokeMethod(service, "normalizeTower", "BlockE");
        assertEquals("E", nt6);
    }
}
   /* @Test
    void buildSummaries_produces_expected_summaries_for_various_designations() {
        // Employee header rows: [sNo, employeeId, name, designation]
        Object[] emp1 = new Object[]{0, "E001", "Alice", "Staff Nurse"};
        Object[] emp2 = new Object[]{0, "E002", "Bob", "Caretaker"};
        List<Object[]> headers = Arrays.asList(emp1, emp2);

        // Define time window and location
        LocalDateTime start = LocalDateTime.of(2025, 1, 1, 0, 0);
        LocalDateTime end = start.plusDays(1);
        String location = "MVL";

        // Alice (Staff Nurse: 15-minute interval) - 4 swipes at separate 15-min buckets
        List<Object[]> aliceSwipes = new ArrayList<>();
        aliceSwipes.add(new Object[]{Timestamp.valueOf(start.withHour(6).withMinute(0).withSecond(0)), "Tower-A"});
        aliceSwipes.add(new Object[]{Timestamp.valueOf(start.withHour(6).withMinute(15).withSecond(0)), "Tower-B"});
        aliceSwipes.add(new Object[]{Timestamp.valueOf(start.withHour(6).withMinute(30).withSecond(0)), "Tower-A"});
        aliceSwipes.add(new Object[]{Timestamp.valueOf(start.withHour(6).withMinute(45).withSecond(0)), "Tower-B"});

        // Bob (Caretaker: 30-minute interval) - two swipes in same 30-min bucket + one in next
        List<Object[]> bobSwipes = new ArrayList<>();
        bobSwipes.add(new Object[]{Timestamp.valueOf(start.withHour(6).withMinute(5).withSecond(0)), "Tower-A"});
        bobSwipes.add(new Object[]{Timestamp.valueOf(start.withHour(6).withMinute(10).withSecond(0)), "Tower-A"});
        bobSwipes.add(new Object[]{Timestamp.valueOf(start.withHour(7).withMinute(0).withSecond(0)), "Tower-B"});

        // Mock repository responses
        when(repository.getTowerSwipeRecordsNative(
                ArgumentMatchers.eq("E001"),
                ArgumentMatchers.eq(start),
                ArgumentMatchers.eq(end),
                ArgumentMatchers.eq(location)))
                .thenReturn(aliceSwipes);

        when(repository.getTowerSwipeRecordsNative(
                ArgumentMatchers.eq("E002"),
                ArgumentMatchers.eq(start),
                ArgumentMatchers.eq(end),
                ArgumentMatchers.eq(location)))
                .thenReturn(bobSwipes);

        // Execute
        List<EmployeeFloorSummary> summaries = service.buildSummaries(headers, start, end, location);

        // Validate summary count and presence
        assertEquals(2, summaries.size());

        EmployeeFloorSummary alice = summaries.stream().filter(s -> "E001".equals(s.getEmployeeId())).findFirst().orElse(null);
        EmployeeFloorSummary bob = summaries.stream().filter(s -> "E002".equals(s.getEmployeeId())).findFirst().orElse(null);

        assertNotNull(alice);
        assertNotNull(bob);

        // Alice assertions
        // rawCount (unwantedpunch) should be number of unique hh:mm:ss timestamps -> 4
        assertEquals(4L, alice.getRawCount().longValue());
        // expectedPunch for non-24h role = 8*60 / 15 = 32
        assertEquals(32L, alice.getExpectedPunch().longValue());
        // total (valid punches) should be bucket count -> 4
        assertEquals(4L, alice.getTotal().longValue());
        // missingPunch = expected - total
        assertEquals(Math.max(32L - 4L, 0L), alice.getMissingPunch().longValue());
        // Tower counts
        assertEquals(2L, alice.getTowerA().longValue());
        assertEquals(2L, alice.getTowerB().longValue());
        assertEquals(0L, alice.getTowerC().longValue());
        assertEquals(0L, alice.getTowerD().longValue());
        assertEquals(0L, alice.getTowerE().longValue());

        // Bob assertions
        // rawCount = 3 unique timestamps
        assertEquals(3L, bob.getRawCount().longValue());
        // expectedPunch = 8*60 / 30 = 16
        assertEquals(16L, bob.getExpectedPunch().longValue());
        // total = buckets (first two swipes dedup into one bucket) => 2
        assertEquals(2L, bob.getTotal().longValue());
        // tower counts: A=1 (one bucket), B=1
        assertEquals(1L, bob.getTowerA().longValue());
        assertEquals(1L, bob.getTowerB().longValue());
        assertEquals(0L, bob.getTowerC().longValue());
        assertEquals(0L, bob.getTowerD().longValue());
        assertEquals(0L, bob.getTowerE().longValue());
    }

    @Test
    void buildSummaries_skips_rows_with_missing_required_columns() {
        // Row missing employeeId (null at index 1) should be skipped
        Object[] badRow = new Object[]{0, null, "Name", "Designation"};
        List<Object[]> headers = Collections.singletonList(badRow);

        LocalDateTime start = LocalDateTime.of(2025, 1, 1, 0, 0);
        LocalDateTime end = start.plusDays(1);

        List<EmployeeFloorSummary> summaries = service.buildSummaries(headers, start, end, "MVL");
        assertTrue(summaries.isEmpty());
    }
}





















/*package com.tamsen.rfidreporttest.service;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.tamsen.rfidreport.model.EmployeeFloorSummary;
import com.tamsen.rfidreport.repository.EmployeeSwipeRepository;
import com.tamsen.rfidreport.service.SummaryService;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SummaryServiceTest {

    @Mock
    EmployeeSwipeRepository repository;

    @InjectMocks
    SummaryService service;

    @BeforeEach
    void setUp() {
        // Inject tower CSV properties used by init()
        ReflectionTestUtils.setField(service, "mvlTowers", "A,B,C");
        ReflectionTestUtils.setField(service, "coimbatoreTowers", "A,B,C,D");
        ReflectionTestUtils.setField(service, "kochiTowers", "A,B");
        ReflectionTestUtils.setField(service, "pallavaramTowers", "A,B,C,D,E");
        ReflectionTestUtils.setField(service, "neelankaraiTowers", "A,B,C");
        ReflectionTestUtils.setField(service, "perungudiTowers", "A,B");
        ReflectionTestUtils.setField(service, "arumbakkamTowers", "A,B,C");
        ReflectionTestUtils.setField(service, "whitefieldTowers", "A,B,C");
        ReflectionTestUtils.setField(service, "kasavanahalliTowers", "A,B");
        ReflectionTestUtils.setField(service, "hyderabadTowers", "A,B,C");

        // default shift start hour (matches @Value default in service)
        ReflectionTestUtils.setField(service, "defaultShiftStartHour", 6);

        // initialize locationTowers map
        service.init();
    }

    @Test
    void csvToList_returnsDefaultsAndParsesCsv() {
        List<String> defaults = service.csvToList(null);
        assertNotNull(defaults);
        assertEquals(5, defaults.size()); // default A..E

        List<String> parsed = service.csvToList(" tower-1 , Tower-2, tower-3 ");
        assertEquals(Arrays.asList("TOWER-1","TOWER-2","TOWER-3"), parsed);
    }

    @Test
    void normalizeDesignation_and_normalizeTower_behaviour() {
        assertEquals("UNKNOWN", service.normalizeDesignation(null));
        assertEquals("STAFF NURSE", service.normalizeDesignation("Staff-Nurse"));
        assertEquals("SENIOR STAFF NURSE", service.normalizeDesignation("  senior   staff-nurse "));
        assertEquals("CARETAKER INTERN", service.normalizeDesignation("caretaker-intern"));

        assertEquals("A", service.normalizeTower("Tower-A"));
        assertEquals("B", service.normalizeTower("TWR B"));
        assertEquals("C", service.normalizeTower("C"));
        assertEquals("UNKNOWN", service.normalizeTower(null));
        assertEquals("12", service.normalizeTower("12"));
        assertEquals("E", service.normalizeTower("BlockE"));
    }

    @Test
    void buildSummaries_produces_expected_summaries_for_various_designations() {
        // Employee header rows: [sNo, employeeId, name, designation]
        Object[] emp1 = new Object[]{0, "E001", "Alice", "Staff Nurse"};
        Object[] emp2 = new Object[]{0, "E002", "Bob", "Caretaker"};
        List<Object[]> headers = Arrays.asList(emp1, emp2);

        // Define time window and location
        LocalDateTime start = LocalDateTime.of(2025, 1, 1, 0, 0);
        LocalDateTime end = start.plusDays(1);
        String location = "MVL";

        // Alice (Staff Nurse: 15-minute interval) - 4 swipes at separate 15-min buckets
        List<Object[]> aliceSwipes = new ArrayList<>();
        aliceSwipes.add(new Object[]{Timestamp.valueOf(start.withHour(6).withMinute(0).withSecond(0)), "Tower-A"});
        aliceSwipes.add(new Object[]{Timestamp.valueOf(start.withHour(6).withMinute(15).withSecond(0)), "Tower-B"});
        aliceSwipes.add(new Object[]{Timestamp.valueOf(start.withHour(6).withMinute(30).withSecond(0)), "Tower-A"});
        aliceSwipes.add(new Object[]{Timestamp.valueOf(start.withHour(6).withMinute(45).withSecond(0)), "Tower-B"});

        // Bob (Caretaker: 30-minute interval) - two swipes in same 30-min bucket + one in next
        List<Object[]> bobSwipes = new ArrayList<>();
        bobSwipes.add(new Object[]{Timestamp.valueOf(start.withHour(6).withMinute(5).withSecond(0)), "Tower-A"});
        bobSwipes.add(new Object[]{Timestamp.valueOf(start.withHour(6).withMinute(10).withSecond(0)), "Tower-A"});
        bobSwipes.add(new Object[]{Timestamp.valueOf(start.withHour(7).withMinute(0).withSecond(0)), "Tower-B"});

        // Mock repository responses
        when(repository.getTowerSwipeRecordsNative(ArgumentMatchers.eq("E001"),
                ArgumentMatchers.eq(start), ArgumentMatchers.eq(end), ArgumentMatchers.eq(location)))
                .thenReturn(aliceSwipes);

        when(repository.getTowerSwipeRecordsNative(ArgumentMatchers.eq("E002"),
                ArgumentMatchers.eq(start), ArgumentMatchers.eq(end), ArgumentMatchers.eq(location)))
                .thenReturn(bobSwipes);

        // Execute
        List<EmployeeFloorSummary> summaries = service.buildSummaries(headers, start, end, location);

        // Validate summary count and presence
        assertEquals(2, summaries.size());

        EmployeeFloorSummary alice = summaries.stream().filter(s -> "E001".equals(s.getEmployeeId())).findFirst().orElse(null);
        EmployeeFloorSummary bob = summaries.stream().filter(s -> "E002".equals(s.getEmployeeId())).findFirst().orElse(null);

        assertNotNull(alice);
        assertNotNull(bob);

        // Alice assertions
        // rawCount (unwantedpunch) should be number of unique hh:mm:ss timestamps -> 4
        assertEquals(4L, alice.getRawCount().longValue());
        // expectedPunch for non-24h role = 8*60 / 15 = 32
        assertEquals(32L, alice.getExpectedPunch().longValue());
        // total (valid punches) should be bucket count -> 4
        assertEquals(4L, alice.getTotal().longValue());
        // missingPunch = expected - total
        assertEquals(Math.max(32L - 4L, 0L), alice.getMissingPunch().longValue());
        // Tower counts
        assertEquals(2L, alice.getTowerA().longValue());
        assertEquals(2L, alice.getTowerB().longValue());
        assertEquals(0L, alice.getTowerC().longValue());
        assertEquals(0L, alice.getTowerD().longValue());
        assertEquals(0L, alice.getTowerE().longValue());

        // Bob assertions
        // rawCount = 3 unique timestamps
        assertEquals(3L, bob.getRawCount().longValue());
        // expectedPunch = 8*60 / 30 = 16
        assertEquals(16L, bob.getExpectedPunch().longValue());
        // total = buckets (first two swipes dedup into one bucket) => 2
        assertEquals(2L, bob.getTotal().longValue());
        // tower counts: A=1 (latest in first bucket), B=1
        assertEquals(1L, bob.getTowerA().longValue());
        assertEquals(1L, bob.getTowerB().longValue());
        assertEquals(0L, bob.getTowerC().longValue());
        assertEquals(0L, bob.getTowerD().longValue());
        assertEquals(0L, bob.getTowerE().longValue());
    }

    @Test
    void buildSummaries_skips_rows_with_missing_required_columns() {
        // Row missing employeeId (null at index 1) should be skipped
        Object[] badRow = new Object[]{0, null, "Name", "Designation"};
        List<Object[]> headers = Collections.singletonList(badRow);

        LocalDateTime start = LocalDateTime.of(2025, 1, 1, 0, 0);
        LocalDateTime end = start.plusDays(1);

        List<EmployeeFloorSummary> summaries = service.buildSummaries(headers, start, end, "MVL");
        assertTrue(summaries.isEmpty());
    }
}*/
