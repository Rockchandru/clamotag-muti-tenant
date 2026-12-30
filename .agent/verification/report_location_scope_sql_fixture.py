"""Portable synthetic SQL boundary smoke. SQLite is NOT MariaDB certification.
Run locally from repo root: python .agent/verification/report_location_scope_sql_fixture.py
"""
import pathlib
import re
import sqlite3

root = pathlib.Path(__file__).resolve().parents[2]
src = root / "Tamsen-Backend/src/main/java/com/tamsen/rfidreport/service/ReportLocationScopeService.java"
java = src.read_text(encoding="utf-8")

def sql_constant(name):
    match = re.search(r'\b' + name + r'\s*=\s*"""(.*?)"""\s*;', java, re.S)
    assert match, name
    # MariaDB BINARY expressions enforce exact source labels. SQLite's default
    # TEXT collation in this fixture is BINARY; strip only the dialect operator.
    return re.sub(r'\bBINARY\s+', '', match.group(1))

join = sql_constant("VALID_OWNERSHIP")
predicate = sql_constant("SCOPE_PREDICATE")
db = sqlite3.connect(":memory:")
db.executescript("""
CREATE TABLE tenants(id INTEGER PRIMARY KEY,client_code TEXT,status TEXT,deleted_at TEXT);
CREATE TABLE companies(id INTEGER PRIMARY KEY,tenant_id INTEGER,status TEXT,deleted_at TEXT);
CREATE TABLE branches(id INTEGER PRIMARY KEY,tenant_id INTEGER,company_id INTEGER,status TEXT,deleted_at TEXT);
CREATE TABLE client_location_master(id INTEGER PRIMARY KEY,client_code TEXT,location TEXT,is_active INTEGER);
CREATE TABLE report_location_ownership(location_master_id INTEGER PRIMARY KEY,tenant_id INTEGER,
 company_id INTEGER,branch_id INTEGER,source_client_code TEXT,source_location TEXT,
 verified_from TEXT,config_active INTEGER,UNIQUE(source_client_code,source_location));
CREATE TABLE client_location_tower_master(id INTEGER PRIMARY KEY,client_code TEXT,location TEXT,tower TEXT,is_active INTEGER);

INSERT INTO tenants VALUES (1,'SYNTH1','ACTIVE',NULL),(2,'SYNTH2','ACTIVE',NULL),(3,'SYNTH3','INACTIVE',NULL);
INSERT INTO companies VALUES (10,1,'ACTIVE',NULL),(11,1,'ACTIVE',NULL),(20,2,'ACTIVE',NULL),(12,1,'INACTIVE',NULL),(30,3,'ACTIVE',NULL);
INSERT INTO branches VALUES (100,1,10,'ACTIVE',NULL),(101,1,10,'ACTIVE',NULL),(110,1,11,'ACTIVE',NULL),
 (200,2,20,'ACTIVE',NULL),(120,1,12,'ACTIVE',NULL),(300,3,30,'ACTIVE',NULL);
INSERT INTO client_location_master VALUES
 (1,'SYNTH1','Site A',1),(2,'SYNTH1','Site B',1),(3,'SYNTH2','Site A',1),
 (4,'SYNTH1','Historic',1),(5,'SYNTH1','Old master',0),(6,'SYNTH1','Renamed',1),
 (7,'SYNTH1','Wrong branch',1),(8,'SYNTH1','Unmapped',1),
 (9,'SYNTH1','Inactive parent',1),(10,'SYNTH1','Second branch',1),(11,'SYNTH3','Inactive tenant',1);
INSERT INTO report_location_ownership VALUES
 (1,1,10,100,'SYNTH1','Site A','2026-01-05',1),(2,1,11,110,'SYNTH1','Site B','2026-01-01',1),
 (3,2,20,200,'SYNTH2','Site A','2026-01-01',1),(4,1,10,100,'SYNTH1','Historic','2026-01-01',0),
 (5,1,10,100,'SYNTH1','Old master','2026-01-01',1),(6,1,10,100,'SYNTH1','renamed','2026-01-01',1),
 (7,1,10,110,'SYNTH1','Wrong branch','2026-01-01',1),
 (9,1,12,120,'SYNTH1','Inactive parent','2026-01-01',1),
 (10,1,10,101,'SYNTH1','Second branch','2026-01-01',1),
 (11,3,30,300,'SYNTH3','Inactive tenant','2026-01-01',1);
INSERT INTO client_location_tower_master VALUES
 (1,'SYNTH1','Site A','NORTH',1),(2,'SYNTH1','Site A','Old tower',0),
 (3,'SYNTH2','Site A','OTHER',1),(4,'SYNTH1','Site B','X7',1),
 (5,'SYNTH1','site a','Wrong case',1),(6,'SYNTH1','Unmapped','U',1);
""")

def params(tenant=1, company=None, branch=None, date="2026-01-10", limit=100, offset=0):
    return dict(tenantId=tenant, clientCode=f"SYNTH{tenant}",companyId=company,branchId=branch,
                date=date,limit=limit,offset=offset)

def locations(p, active=True):
    where = predicate + " AND o.verified_from <= :date " + (
        " AND o.config_active = 1 AND m.is_active = 1 " if active else "")
    total = db.execute("SELECT COUNT(*) " + join + where, p).fetchone()[0]
    rows = db.execute("SELECT m.id " + join + where +
                      " ORDER BY m.location,m.id LIMIT :limit OFFSET :offset", p).fetchall()
    return total, [row[0] for row in rows]

assert locations(params()) == (3, [10, 1, 2])
assert locations(params(company=10)) == (2, [10, 1])
assert locations(params(company=11)) == (1, [2])
assert locations(params(company=10, branch=100)) == (1, [1])
assert locations(params(company=10, branch=110)) == (0, [])
assert locations(params(company=10, branch=100, date="2026-01-04")) == (0, [])
assert locations(params(company=10, branch=100), active=False) == (3, [4, 5, 1])
assert locations(params(tenant=2)) == (1, [3])
assert locations(params(tenant=3)) == (0, [])
assert locations(params(limit=1, offset=1)) == (3, [1])

# Use the same scoped base join and exact tower identity join as the service.
tower_match = re.search(r'String join = VALID_OWNERSHIP \+ """(.*?)"""\s*;', java, re.S)
assert tower_match, "Missing tower join in service"
tower_join = join + re.sub(r'\bBINARY\s+', '', tower_match.group(1))
p = params(company=10, branch=100)
p["locationId"] = 1
where = predicate + " AND m.id=:locationId AND o.verified_from<=:date "
def towers(active):
    extra = " AND o.config_active=1 AND m.is_active=1 AND t.is_active=1" if active else ""
    return db.execute("SELECT t.tower " + tower_join + where + extra + " ORDER BY t.tower,t.id",p).fetchall()
assert towers(True) == [("NORTH",)]
assert towers(False) == [("NORTH",), ("Old tower",)]
p["locationId"]=2
assert towers(True) == []
p["locationId"]=3
assert towers(True) == []
p["locationId"]=8
assert towers(True) == []
try:
    db.execute("INSERT INTO report_location_ownership VALUES (99,1,11,110,'SYNTH1','Site A','2026-01-01',1)")
    raise AssertionError("Duplicate source owner accepted")
except sqlite3.IntegrityError:
    pass
print("PASS synthetic ownership: company/branch/tenant isolation, verified history, inactive config, drift, unmapped, stable paging, dynamic towers, duplicate key.")
