"""Synthetic SQL fixture; SQLite dialect adaptations are not MariaDB certification.
Run from repo root with Python 3. No external DB, dependencies, or customer data.
"""
import pathlib
import re
import sqlite3

root = pathlib.Path(__file__).resolve().parents[2]
base = root / "Tamsen-Backend/src/main/java/com/tamsen/rfidreport/service"
scope_java = (base / "ReportLocationScopeService.java").read_text(encoding="utf-8")
designation_java = (base / "ReportDesignationRoomService.java").read_text(encoding="utf-8")

def constant(src, name, previous):
    expression = re.search(r'\b' + name + r'\s*=\s*(.*?);', src, re.S).group(1)
    pieces = re.findall(r'"""(.*?)"""|"([^"\n]*)"|\b([A-Z][A-Z_]+)\b', expression, re.S)
    return "".join(literal or single or previous[reference] for literal, single, reference in pieces)

q = {}
for name in ("VALID_OWNERSHIP", "SCOPE_PREDICATE"):
    q[name] = constant(scope_java, name, q)
for name in ("PERMITTED", "GROUPED", "COUNT_SQL", "PAGE_SQL"):
    q[name] = constant(designation_java, name, q)

def sql(name):
    # SQLite's fixture TEXT collation is binary. Implement MariaDB functions below.
    return re.sub(r'\bBINARY\s+', '', q[name])

db = sqlite3.connect(":memory:")
db.executescript("""
CREATE TABLE tenants(id INTEGER PRIMARY KEY,client_code TEXT,status TEXT,deleted_at TEXT);
CREATE TABLE companies(id INTEGER PRIMARY KEY,tenant_id INTEGER,status TEXT,deleted_at TEXT);
CREATE TABLE branches(id INTEGER PRIMARY KEY,tenant_id INTEGER,company_id INTEGER,status TEXT,deleted_at TEXT);
CREATE TABLE client_location_master(id INTEGER PRIMARY KEY,client_code TEXT,location TEXT,is_active INTEGER);
CREATE TABLE report_location_ownership(location_master_id INTEGER PRIMARY KEY,tenant_id INTEGER,
 company_id INTEGER,branch_id INTEGER,source_client_code TEXT,source_location TEXT,verified_from TEXT,config_active INTEGER);
CREATE TABLE client_location_tower_master(id INTEGER PRIMARY KEY,client_code TEXT,location TEXT,tower TEXT,is_active INTEGER);
CREATE TABLE main(client_code TEXT,location TEXT,tower TEXT,room_number TEXT,date TEXT,time_from_device TEXT,
 designation TEXT,employee_no TEXT,name TEXT);
INSERT INTO tenants VALUES (1,'T1','ACTIVE',NULL),(2,'T2','ACTIVE',NULL);
INSERT INTO companies VALUES (10,1,'ACTIVE',NULL),(11,1,'ACTIVE',NULL),(20,2,'ACTIVE',NULL);
INSERT INTO branches VALUES (100,1,10,'ACTIVE',NULL),(110,1,11,'ACTIVE',NULL),(200,2,20,'ACTIVE',NULL);
INSERT INTO client_location_master VALUES (1,'T1','Site A',1),(2,'T1','Site B',1),(3,'T2','Site A',1),(4,'T1','New',1);
INSERT INTO report_location_ownership VALUES
 (1,1,10,100,'T1','Site A','2025-01-05',1),(2,1,11,110,'T1','Site B','2025-01-05',1),
 (3,2,20,200,'T2','Site A','2025-01-05',1),(4,1,10,100,'T1','New','2025-01-10',1);
INSERT INTO client_location_tower_master VALUES
 (1,'T1','Site A','NORTH',1),(2,'T1','Site A','SOUTH',1),(3,'T2','Site A','NORTH',1),(4,'T1','Site B','NORTH',1);
INSERT INTO main VALUES
 ('T1','Site A','NORTH','101','2025-01-09','09:00:00','Doctor','E01','Alice'),
 ('T1','Site A','NORTH','101','2025-01-10','08:00:00','Doctor','E01','Alice'),
 ('T1','Site A','SOUTH','101','2025-01-10','10:00:00','Doctor','E01','Alice'),
 ('T1','Site A','NORTH','102','2025-01-10','09:00:00','Nurse','E_02','Bob'),
 ('T1','Site A','NORTH','999','2025-01-11','09:00:00','Doctor','E01','Alice'),
 ('T1','Site B','NORTH','101','2025-01-10','09:00:00','Doctor','E01','Other'),
 ('T2','Site A','NORTH','101','2025-01-10','09:00:00','Doctor','E01','Other tenant'),
 ('T1','site a','NORTH','998','2025-01-10','09:00:00','Doctor','E01','Wrong case'),
 ('T1','Unmapped','NORTH','997','2025-01-10','09:00:00','Doctor','E01','Unmapped'),
 ('T1','New','NORTH','100','2025-01-10','09:00:00','Doctor','E01','Partial history');
""")
def run(**overrides):
    p = dict(tenantId=1, clientCode="T1", companyId=10, branchId=100, locationId=None,
             towerId=None, employeeSearch="", employeePrefix="%", designationSearch="", designationPrefix="%",
             fromDate="2025-01-09", toDate="2025-01-10", limit=25, offset=0)
    p.update(overrides)
    return db.execute(sql("COUNT_SQL"), p).fetchone()[0], db.execute(sql("PAGE_SQL"), p).fetchall()

count, rows = run()
assert count == 3, (count, rows)
assert rows[0] == ("Doctor","E01","Alice","101","NORTH","Site A",2,"08:00:00","09:00:00"), rows
assert run(limit=1, offset=1) == (count, rows[1:2])
assert run(towerId=2) == (1, rows[1:2])
assert run(towerId=3) == (0, [])
assert run(locationId=2) == (0, [])
assert run(locationId=4) == (0, [])
assert run(employeeSearch="E_", employeePrefix="E!_%") == (1, rows[2:])
assert run(designationSearch="Doc", designationPrefix="Doc%") == (2, rows[:2])
assert run(companyId=None, branchId=None)[0] == 4
assert run(tenantId=2, clientCode="T2", companyId=20, branchId=200)[0] == 1
assert run(fromDate="2025-01-10")[0] == 4
print("PASS designation room SQL: exact ownership, same-client company isolation, cross-tenant/tower isolation, full verified history, inclusive dates, escaped prefix search, DB count and paging.")
