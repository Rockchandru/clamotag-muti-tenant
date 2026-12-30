"""Portable SQLite fixture for the extracted Night SQL (not a MariaDB integration test).

Run from repository root: python .agent/verification/report_night_sql_fixture.py
Only synthetic in-memory data. Adapt MariaDB dialect functions and binary keys.
"""
from pathlib import Path
import datetime as dt
import re
import sqlite3

ROOT = Path(__file__).resolve().parents[2]
BASE = ROOT / "Tamsen-Backend/src/main/java/com/tamsen/rfidreport/service"
service = (BASE / "ReportNightService.java").read_text(encoding="utf-8")
scope = (BASE / "ReportLocationScopeService.java").read_text(encoding="utf-8")


def block(src, name):
    return re.search(r'\b' + name + r'\s*=\s*"""(.*?)""";', src, re.S).group(1)


permitted = block(service, "PERMITTED").replace(
    '""" + VALID_OWNERSHIP + SCOPE_PREDICATE + """',
    block(scope, "VALID_OWNERSHIP") + block(scope, "SCOPE_PREDICATE"))
base = block(service, "BASE").replace('""" + PERMITTED + """', permitted)


def sqlite_sql(sql):
    sql = re.sub(r"CONVERT\(([\w.]+) USING utf8(?:mb4)?\)", r"\1", sql)
    sql = re.sub(r"COLLATE utf8(?:mb4)?_unicode_ci", "COLLATE NOCASE", sql)
    sql = sql.replace("BINARY TRIM(e.employee_no)", "CAST(TRIM(e.employee_no) AS BLOB)")
    sql = sql.replace("BINARY COALESCE(NULLIF(TRIM(e.room_number), ''), NULLIF(TRIM(e.location), ''), 'UNKNOWN')",
                      "CAST(COALESCE(NULLIF(TRIM(e.room_number), ''), NULLIF(TRIM(e.location), ''), 'UNKNOWN') AS BLOB)")
    sql = sql.replace("BINARY UPPER(m.designation)", "UPPER(m.designation) COLLATE NOCASE")
    sql = re.sub(r"BINARY ([\w.]+|:\w+)", r"CAST(\1 AS BLOB)", sql)
    sql = sql.replace("TIMESTAMPDIFF(SECOND,", "TIMESTAMPDIFF('SECOND',")
    # Order of encoded room tokens does not affect the existing Java formatter.
    sql = sql.replace("GROUP_CONCAT(HEX(room_label) ORDER BY room_key SEPARATOR ',')", "GROUP_CONCAT(HEX(room_label), ',')")
    sql = sql.replace("CHAR_LENGTH(", "LENGTH(")
    return sql


conn = sqlite3.connect(":memory:")
conn.row_factory = sqlite3.Row
conn.create_function("TIMESTAMP", 2, lambda d, t: d + " " + t if d and t else None)
conn.create_function("TIMESTAMPDIFF", 3, lambda unit, a, b: int((dt.datetime.fromisoformat(b) - dt.datetime.fromisoformat(a)).total_seconds()) if b else None)
conn.create_function("TIME_TO_SEC", 1, lambda t: sum(int(n)*m for n, m in zip(t.split(":"), (3600,60,1))) if t else None)
conn.create_function("GREATEST", 2, max)
conn.create_function("MOD", 2, lambda a, b: a % b)
conn.executescript("""
CREATE TABLE tenants(id,client_code,status,deleted_at);
CREATE TABLE companies(id,tenant_id,status,deleted_at);
CREATE TABLE branches(id,tenant_id,company_id,status,deleted_at);
CREATE TABLE client_location_master(id,client_code,location,is_active);
CREATE TABLE report_location_ownership(location_master_id,tenant_id,company_id,branch_id,source_client_code,source_location,verified_from);
CREATE TABLE main(sno INTEGER PRIMARY KEY,client_code,location,employee_no,name,designation,room_number,date,time_from_device);
CREATE TABLE designation_interval_rules(rule_id,designation,interval_minutes,effective_date);
INSERT INTO tenants VALUES(1,'SYNTH','ACTIVE',NULL),(2,'OTHER','ACTIVE',NULL);
INSERT INTO companies VALUES(10,1,'ACTIVE',NULL),(20,1,'ACTIVE',NULL),(30,2,'ACTIVE',NULL);
INSERT INTO branches VALUES(100,1,10,'ACTIVE',NULL),(200,1,20,'ACTIVE',NULL),(300,2,30,'ACTIVE',NULL);
INSERT INTO client_location_master VALUES (1,'SYNTH','SITE-A',1),(2,'SYNTH','SITE-B',1),(3,'OTHER','SITE-A',1),(4,'SYNTH','FUTURE',1);
INSERT INTO report_location_ownership VALUES
(1,1,10,100,'SYNTH','SITE-A','2025-01-01'),
(2,1,20,200,'SYNTH','SITE-B','2025-01-01'),
(3,2,30,300,'OTHER','SITE-A','2025-01-01'),
(4,1,10,100,'SYNTH','FUTURE','2025-01-16');
INSERT INTO designation_interval_rules VALUES(1,'Nurse',30,'2025-01-01'),(2,'Nurse',1,'2025-01-16'),(3,'Executive',15,'2025-01-01');
""")
day = "2025-01-15"
next_day = "2025-01-16"
start = day + " 22:00:00"
end = next_day + " 06:00:00"
raw = []


def add(employee, room, times, *, location="SITE-A", client="SYNTH", designation="Nurse", name="Synthetic"):
    for stamp in times:
        d, t = stamp.split(" ")
        raw.append((len(raw)+1, client, location, employee, name, designation, room, d, t))


# Deliberately includes duplicate and close punches, a non-adjacent greedy
# window boundary, overnight punches, case-distinct rooms, and exact end.
add("E1", "R", [day+" "+t for t in ("21:59:59","22:00:00","22:00:00","22:00:20","22:00:40",
                                      "22:29:59","22:30:05","22:30:35","23:00:35")])
add("E1", "r", [next_day+" "+t for t in ("00:00:00","00:05:00","00:30:00","06:00:00")])
add("E2", "X", [day+" 22:15:00",day+" 22:16:00"], designation="Executive", name="Second")
add("EX", "X", [day+" 22:15:00",day+" 22:16:00"], designation="Excluded")
for owner, loc, client in (("SIB","SITE-B","SYNTH"),("OTHER","SITE-A","OTHER"),("FUT","FUTURE","SYNTH"),("UNMAP","UNKNOWN","SYNTH")):
    add(owner, "R", [day+" 22:20:00",day+" 22:21:00"], location=loc, client=client)
add("CASE", "R", [day+" 22:20:00",day+" 22:21:00"], location="site-a")
conn.executemany("INSERT INTO main VALUES (?,?,?,?,?,?,?,?,?)", raw)
params = dict(tenantId=1, clientCode="SYNTH", companyId=10, branchId=100, locationId=None,
              nightDate=day, startDate=day, endDate=next_day, windowStart=start, windowEnd=end,
              employeeSearch="", employeePrefix="%", designationSearch="", designationPrefix="%",
              hasExcluded=1, excluded="EXCLUDED", debounce=30, minPunches=1, forExport=0, limit=25, offset=0)


def run(mode, **overrides):
    return conn.execute(sqlite_sql((base + block(service, mode) + block(service, "PAGE")).replace('""" + RULE_INTERVAL + """', block(service, "RULE_INTERVAL"))),
                        {**params, **overrides}).fetchall()


def reference(mode, employee):
    rooms = {}
    for _, client, loc, emp, _, dept, room, d, t in raw:
        if client != "SYNTH" or loc != "SITE-A" or emp != employee or not start <= d+" "+t < end:
            continue
        rooms.setdefault(room, set()).add(dt.datetime.fromisoformat(d+" "+t))
    result = 0
    interval = 15 if employee == "E2" else 30
    for instants in rooms.values():
        ordered = sorted(instants)
        if mode in ("ACTUAL", "SHORT_ACTUAL"):
            result += sum(0 < (b-a).total_seconds() <= 43200 for a,b in zip(ordered[::2],ordered[1::2]))
        else:
            last_accepted = last_window = None
            for t in ordered:
                if last_accepted is None or (t-last_accepted).total_seconds() >= 30:
                    last_accepted = t
                    if last_window is None or (t-last_window).total_seconds() >= interval*60:
                        result += 1
                        last_window = t
    return result


for mode in ("SHORT_ACTUAL", "ACTUAL", "COLLAPSED"):
    rows = run(mode)
    assert all(r["total"] == 2 and r["complete"] == 1 for r in rows)
    assert {r["employee_id"] for r in rows} == {"E1","E2"}
    assert len(rows) == 2
    for r in rows:
        decoded = {bytes.fromhex(token).decode("utf-8") for token in r["room_hex"].split(",")}
        assert len(r["room_hex"]) == r["room_hex_length"]
        assert decoded == ({"R","r"} if r["employee_id"] == "E1" else {"X"})
        assert r["total_punch"] == reference(mode, r["employee_id"]), (mode, dict(r))
        assert r["interval_minutes"] == (30 if r["employee_id"] == "E1" else 15)
    assert run(mode, limit=1)[0]["employee_id"] == "E2"
    second = run(mode, limit=1, offset=1)
    assert len(second) == 2 and second[0]["row_no"] == 1 and second[1]["employee_id"] == "E1"
    empty = run(mode, offset=99)
    assert len(empty) == 1 and empty[0]["total"] == 2 and empty[0]["row_no"] == 1
    assert run(mode, locationId=2) == []
    assert run(mode, locationId=4) == []
    assert run(mode, employeeSearch="E1", employeePrefix="E1%")[0]["total"] == 1
    assert run(mode, designationSearch="Nurse", designationPrefix="Nurse%")[0]["total"] == 1
    assert len(run(mode, forExport=1, limit=1)) == 1
    assert run(mode, forExport=1, limit=1)[0]["total"] == 2
    assert run(mode, minPunches=999)[0]["total"] == 0

# Longer than 12-hour custom night: first 13-hour pair is rejected,
# second minute-long pair is accepted. Short-window shortcut is not used here.
add("LONG", "L", [day+" 06:00:00",day+" 19:00:00",next_day+" 02:00:00",next_day+" 02:01:00"])
conn.execute("DELETE FROM main WHERE employee_no = 'LONG'")
conn.executemany("INSERT INTO main VALUES (?,?,?,?,?,?,?,?,?)", raw[-4:])
long_rows = run("ACTUAL", windowStart=day+" 06:00:00", windowEnd=next_day+" 05:00:00",
                employeeSearch="LONG", employeePrefix="LONG%")
assert len(long_rows) == 1 and long_rows[0]["total_punch"] == 1

print("PASS: single-chain Night SQL short/long ACTUAL and ALL greedy parity, scopes, metadata, paging/count sentinel, encoded room length and export cap (SQLite adaptation).")
