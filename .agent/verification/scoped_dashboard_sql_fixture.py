"""Read-only synthetic SQLite adaptation of scoped dashboard Java SQL; not MariaDB runtime."""
import re
import sqlite3
from pathlib import Path

base = Path(__file__).resolve().parents[2] / "Tamsen-Backend/src/main/java/com/tamsen/rfidreport/service"
# Repo layout when committed; flat local authoring layout for this isolated fixture.
if not base.exists():
    base = Path(__file__).resolve().parent
scope = (base / "ReportLocationScopeService.java").read_text()
service = (base / "ScopedDashboardService.java").read_text()

def expand(source, name):
    expr = re.search(r"static final String " + name + r"\s*=\s*(.*?);", source, re.S).group(1)
    tokens = re.findall(r'"""(.*?)"""|([A-Za-z_][A-Za-z_0-9.]*)', expr, re.S)
    result = ""
    for literal, ref in tokens:
        if literal:
            result += literal
        elif ref.startswith("ReportLocationScopeService."):
            result += expand(scope, ref.rsplit(".", 1)[-1])
        elif ref:
            result += expand(service, ref)
    return result

def sql(name):
    q = expand(service, name)
    q = re.sub(r"CONVERT\(([^()]+) USING utf8\) COLLATE utf8_unicode_ci", r"\1", q)
    q = re.sub(r"DATE_ADD\(([^,]+), INTERVAL 1 DAY\)", r"DATE(\1, '+1 day')", q)
    q = re.sub(r"BINARY (TRIM\([^()]+\)|[\w.:]+)", r"CAST(\1 AS BLOB)", q)
    return q

db = sqlite3.connect(":memory:")
db.row_factory = sqlite3.Row
db.executescript("""
CREATE TABLE tenants(id INTEGER,client_code TEXT,status TEXT,deleted_at TEXT);
CREATE TABLE companies(id INTEGER,tenant_id INTEGER,status TEXT,deleted_at TEXT);
CREATE TABLE branches(id INTEGER,tenant_id INTEGER,company_id INTEGER,status TEXT,deleted_at TEXT);
CREATE TABLE client_location_master(id INTEGER,client_code TEXT,location TEXT);
CREATE TABLE report_location_ownership(location_master_id INTEGER,tenant_id INTEGER,company_id INTEGER,branch_id INTEGER,source_client_code TEXT,source_location TEXT,verified_from TEXT);
CREATE TABLE main(client_code TEXT COLLATE NOCASE,location TEXT COLLATE NOCASE,date TEXT,employee_no TEXT);
CREATE TABLE activeunits_table(client_code TEXT COLLATE NOCASE,location TEXT COLLATE NOCASE,created_at TEXT,no_of_devices INTEGER);
INSERT INTO tenants VALUES(1,'TEST-A','ACTIVE',NULL),(2,'TEST-B','ACTIVE',NULL);
INSERT INTO companies VALUES(10,1,'ACTIVE',NULL),(20,1,'ACTIVE',NULL),(30,1,'INACTIVE',NULL),(40,2,'ACTIVE',NULL);
INSERT INTO branches VALUES(100,1,10,'ACTIVE',NULL),(101,1,10,'ACTIVE',NULL),(200,1,20,'ACTIVE',NULL),(300,1,30,'ACTIVE',NULL),(400,2,40,'ACTIVE',NULL);
INSERT INTO client_location_master VALUES(1,'TEST-A','ALPHA'),(2,'TEST-A','BETA'),(3,'TEST-A','OTHER'),(4,'TEST-A','INVALID'),(5,'TEST-B','ALPHA'),(6,'TEST-A','FUTURE');
INSERT INTO report_location_ownership VALUES
  (1,1,10,100,'TEST-A','ALPHA','2026-01-02'),
  (2,1,10,101,'TEST-A','BETA','2026-01-02'),
  (3,1,20,200,'TEST-A','OTHER','2026-01-02'),
  (4,1,30,300,'TEST-A','INVALID','2026-01-02'),
  (5,2,40,400,'TEST-B','ALPHA','2026-01-02'),
  (6,1,10,100,'TEST-A','FUTURE','2026-02-01');
INSERT INTO main VALUES
 ('TEST-A','ALPHA','2026-01-01','E0'),
 ('TEST-A','ALPHA','2026-01-02','E1'),
 ('TEST-A','ALPHA','2026-01-03','E1'),
 ('TEST-A','ALPHA','2026-01-03',''),
 ('TEST-A','BETA','2026-01-03','E1'),
 ('TEST-A','BETA','2026-01-03','E2'),
 ('TEST-A','OTHER','2026-01-03','E3'),
 ('TEST-A','INVALID','2026-01-03','E4'),
 ('TEST-B','ALPHA','2026-01-03','E5'),
 ('test-a','ALPHA','2026-01-03','E6'),
 ('TEST-A','alpha','2026-01-03','E7'),
 ('TEST-A','FUTURE','2026-01-03','E8'),
 ('TEST-A','ALPHA','2026-01-04','E9');
INSERT INTO activeunits_table VALUES
 ('TEST-A','ALPHA','2026-01-01 01:00:00',99),
 ('TEST-A','ALPHA','2026-01-02 05:00:00',7),
 ('TEST-A','ALPHA','2026-01-03 05:00:00',2),
 ('TEST-A','ALPHA','2026-01-03 06:00:00',3),
 ('TEST-A','ALPHA','2026-01-04 05:00:00',99),
 ('TEST-A','OTHER','2026-01-03 05:00:00',99),
 ('TEST-B','ALPHA','2026-01-03 05:00:00',99),
 ('test-a','ALPHA','2026-01-03 05:00:00',99),
 ('TEST-A','alpha','2026-01-03 05:00:00',99);
""")
params = dict(tenantId=1, clientCode="TEST-A", companyId=10, branchId=None,
              fromDate="2026-01-01", toDate="2026-01-03", limit=1, offset=0)
def rows(name, **overrides):
    return [dict(r) for r in db.execute(sql(name), params | overrides)]
assert rows("TOTALS") == [{"punches": 5, "punching_staff": 2}]
assert rows("COVERAGE") == [{"locations": 2, "locations_with_snapshot": 1, "devices": 5}]
assert rows("PAGE") == [{"location_id": 1, "location": "ALPHA", "verified_from": "2026-01-02",
                         "punches": 3, "punching_staff": 1, "devices": 5, "snapshot_date": "2026-01-03"}]
assert rows("PAGE", offset=1)[0]["location"] == "BETA"
assert rows("PAGE", offset=1)[0]["devices"] is None
assert rows("PAGE", offset=2) == []
assert rows("TOTALS", branchId=100) == [{"punches": 3, "punching_staff": 1}]
assert rows("COVERAGE", branchId=100)[0]["locations"] == 1
assert rows("PAGE", companyId=20)[0]["location"] == "OTHER"
assert rows("COVERAGE", companyId=30)[0]["locations"] == 0
assert rows("TOTALS", tenantId=2) == [{"punches": 0, "punching_staff": 0}]
assert rows("TOTALS", fromDate="2026-01-01", toDate="2026-01-01") == [{"punches": 0, "punching_staff": 0}]
assert rows("COVERAGE", toDate="2026-01-01") == [{"locations": 0, "locations_with_snapshot": 0, "devices": None}]
assert rows("TOTALS", fromDate="2026-01-04", toDate="2026-01-04") == [{"punches": 1, "punching_staff": 1}]
assert rows("TOTALS", fromDate="2026-01-05", toDate="2026-01-05") == [{"punches": 0, "punching_staff": 0}]
print("PASS scoped dashboard extracted SQL: company/branch, same-client and cross-tenant isolation, exact case, verified history, distinct staff, empty days, device cutoff/coverage and database paging")
