"""Synthetic SQL fixture; SQLite dialect adaptations are not MariaDB certification.
Run from repo root with Python 3. No external DB, dependencies, or customer data.
"""
import pathlib
import re
import sqlite3

root = pathlib.Path(__file__).resolve().parents[2]
base = root / "Tamsen-Backend/src/main/java/com/tamsen/rfidreport/service"
scope_java = (base / "ReportLocationScopeService.java").read_text(encoding="utf-8")
offline_java = (base / "ReportOfflineRoomService.java").read_text(encoding="utf-8")

def constant(src, name, previous):
    expression = re.search(r'\b' + name + r'\s*=\s*(.*?);', src, re.S).group(1)
    pieces = re.findall(r'"""(.*?)"""|\b([A-Z][A-Z_]+)\b', expression, re.S)
    return "".join(literal if literal else previous[reference] for literal, reference in pieces)

q = {}
for name in ("VALID_OWNERSHIP", "SCOPE_PREDICATE"):
    q[name] = constant(scope_java, name, q)
for name in ("PERMITTED", "ROOMS", "COUNT_SQL", "PAGE_SQL", "COUNTED_PAGE_SQL"):
    q[name] = constant(offline_java, name, q)

def sql(name, baseline=False):
    # SQLite's fixture TEXT collation is binary. Implement MariaDB functions below.
    statement = q[name]
    if not baseline and name != "PERMITTED":
        # Extract the exact selected-location predicate from Java; SQLite does
        # not implement MariaDB FORCE INDEX so only its result semantics run here.
        selected = re.search(r'static String selectedIndexSql.*?\.replace\("WHERE e\.date >= p\.verified_from AND e\.date <= :toDate",\s*"""(.*?)"""', offline_java, re.S).group(1)
        statement = statement.replace("WHERE e.date >= p.verified_from AND e.date <= :toDate", selected)
    statement = re.sub(r'\bBINARY\s+', '', statement)
    return re.sub(r"CONVERT\(([^()]+) USING utf8\) COLLATE utf8_unicode_ci", r"\1", statement)

db = sqlite3.connect(":memory:")
db.create_function("LOCATE", 2, lambda needle, s: s.find(needle) + 1 if s is not None else None)
def time_to_sec(t):
    if t is None:
        return None
    negative = t.startswith("-")
    h, m, s = map(int, t.lstrip("-").split(":"))
    return (-1 if negative else 1) * (h * 3600 + m * 60 + s)
db.create_function("TIME_TO_SEC", 1, time_to_sec)
db.create_function("TIMESTAMP", 2, lambda d, t: d + " " + t if d and t else None)

db.executescript("""
CREATE TABLE tenants(id INTEGER PRIMARY KEY,client_code TEXT,status TEXT,deleted_at TEXT);
CREATE TABLE companies(id INTEGER PRIMARY KEY,tenant_id INTEGER,status TEXT,deleted_at TEXT);
CREATE TABLE branches(id INTEGER PRIMARY KEY,tenant_id INTEGER,company_id INTEGER,status TEXT,deleted_at TEXT);
CREATE TABLE client_location_master(id INTEGER PRIMARY KEY,client_code TEXT,location TEXT,is_active INTEGER);
CREATE TABLE report_location_ownership(location_master_id INTEGER PRIMARY KEY,tenant_id INTEGER,
 company_id INTEGER,branch_id INTEGER,source_client_code TEXT,source_location TEXT,
 verified_from TEXT,config_active INTEGER);
CREATE TABLE client_location_tower_master(id INTEGER PRIMARY KEY,client_code TEXT,location TEXT,tower TEXT,is_active INTEGER);
CREATE TABLE main(client_code TEXT,location TEXT,tower TEXT,room_number TEXT,date TEXT,time_from_device TEXT,time_of_sheet_update TEXT);

INSERT INTO tenants VALUES (1,'T1','ACTIVE',NULL),(2,'T2','ACTIVE',NULL);
INSERT INTO companies VALUES (10,1,'ACTIVE',NULL),(11,1,'ACTIVE',NULL),(20,2,'ACTIVE',NULL);
INSERT INTO branches VALUES (100,1,10,'ACTIVE',NULL),(110,1,11,'ACTIVE',NULL),(200,2,20,'ACTIVE',NULL);
INSERT INTO client_location_master VALUES (1,'T1','Site A',1),(2,'T1','Site B',1),(3,'T2','Site A',1),(4,'T1','Historic',0);
INSERT INTO report_location_ownership VALUES
 (1,1,10,100,'T1','Site A','2025-01-05',1),(2,1,11,110,'T1','Site B','2025-01-05',1),
 (3,2,20,200,'T2','Site A','2025-01-05',1),(4,1,10,100,'T1','Historic','2025-01-05',0);
INSERT INTO client_location_tower_master VALUES
 (1,'T1','Site A','NORTH',1),(2,'T1','Site A','SOUTH',1),(3,'T2','Site A','NORTH',1),(4,'T1','Site B','NORTH',1);
INSERT INTO main VALUES
 ('T1','Site A','NORTH','101','2025-01-09','08:00:00','2025-01-09 08:05:00'),
 ('T1','Site A','NORTH','101','2025-01-09','09:00:00','2025-01-09 09:05:00'),
 ('T1','Site A','NORTH','101','2025-01-09','11:00:00','2025-01-11 00:00:00'),
 ('T1','Site A','SOUTH','101','2025-01-10','08:00:00','2025-01-10 08:05:00'),
 ('T1','Site A','NORTH','102','2025-01-08',NULL,'2025-01-08 08:05:00'),
 ('T1','Site A','NORTH','103','2025-01-08','25:00:00','2025-01-08 08:05:00'),
 ('T1','Site A','NORTH','104','2025-01-11','08:00:00','2025-01-11 08:05:00'),
 ('T1','Site A','NORTH','105','2025-01-04','08:00:00','2025-01-04 08:05:00'),
 ('T1','Site A','NORTH','106','2025-01-09','23:00:00','2025-01-10 00:00:00'),
 ('T1','Site A','NORTH','107','2025-01-09','08:00:00','2025-01-09 08:05:00'),
 ('T1','Site A','NORTH','107','2025-01-10','23:00:00','2025-01-11 00:00:00'),
 ('T1','Site B','NORTH','101','2025-01-09','10:00:00','2025-01-09 10:05:00'),
 ('T2','Site A','NORTH','101','2025-01-10','10:00:00','2025-01-10 10:05:00'),
 ('T1','Unmapped','NORTH','999','2025-01-09','10:00:00','2025-01-09 10:05:00'),
 ('T1','site a','NORTH','999','2025-01-09','10:00:00','2025-01-09 10:05:00'),
 ('T1','Historic','OLD','501','2025-01-09','10:00:00','2025-01-09 10:05:00');
""")

def run(**overrides):
    p = dict(tenantId=1, clientCode="T1", companyId=10, branchId=100, locationId=1,
             towerId=None, roomSearch="", toDate="2025-01-10", start="2025-01-10 00:00:00",
             end="2025-01-11 00:00:00", limit=25, offset=0)
    p.update(overrides)
    selected = db.execute(sql("PERMITTED"), p).fetchall() if p["locationId"] is not None else []
    p["sourceLocation"] = selected[0][1] if len(selected) == 1 else None
    p["historyFrom"] = selected[0][3] if len(selected) == 1 else None
    counts = db.execute(sql("COUNT_SQL", baseline=True), p).fetchone()
    old_rows = db.execute(sql("PAGE_SQL", baseline=True), p).fetchall()
    assert db.execute(sql("COUNT_SQL"), p).fetchone() == counts
    assert db.execute(sql("PAGE_SQL"), p).fetchall() == old_rows
    counted = db.execute(sql("COUNTED_PAGE_SQL"), p).fetchall()
    new_counts = counted[0][6:9] if counted else (0, 0, 0)
    new_rows = [r[:5] for r in counted
                if r[5] == 0 and p["offset"] < r[9] <= p["offset"] + p["limit"]]
    assert new_counts == counts and new_rows == old_rows, (new_counts, counts, new_rows, old_rows)
    assert len(counted) <= p["limit"] + 1
    return counts, old_rows

counts, rows = run()
assert counts == (6, 2, 4), counts
assert rows == [(1, "Site A", "NORTH", "101", "2025-01-09 09:00:00"),
                (1, "Site A", "NORTH", "102", None),
                (1, "Site A", "NORTH", "103", None),
                (1, "Site A", "NORTH", "107", "2025-01-09 08:00:00")], rows
assert run(limit=2, offset=2) == (counts, rows[2:])
assert run(limit=2, offset=10) == (counts, [])
assert run(limit=2, offset=0) == (counts, rows[:2])
assert run(towerId=2) == ((1, 1, 0), [])
assert run(roomSearch="101") == ((2, 1, 1), [rows[0]])
assert run(locationId=None)[0] == (7, 2, 5)
assert run(locationId=None, companyId=None, branchId=None)[0] == (8, 2, 6)
assert run(locationId=2) == ((0, 0, 0), [])
assert run(locationId=3) == ((0, 0, 0), [])
assert run(tenantId=2, clientCode="T2", companyId=20, branchId=200, locationId=3) == ((1, 1, 0), [])
assert run(towerId=3) == ((0, 0, 0), [])
print("PASS offline room SQL: exact ownership, tower identities, verified history, receipt cutoffs, actual last punch, unknown time, search, count and pagination, single counted page parity and sentinel handling.")
