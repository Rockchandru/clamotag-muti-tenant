"""Source-extracted SQLite probe of scheduled exact ownership, tower and
replacement SQL. Dialect adaptation strips FOR UPDATE/BINARY; SQLite text
comparisons are case-sensitive here. Not a MariaDB lock/transaction test."""
import pathlib, re, sqlite3
root=pathlib.Path(__file__).resolve().parents[2]
service=root/"Tamsen-Backend/src/main/java/com/tamsen/rfidreport/service"
source=(service/"ReportDynamicRollupService.java").read_text()
scope=(service/"ReportLocationScopeService.java").read_text()
legacy=(service/"ReportRollupService.java").read_text()
scheduler=(service.parent/"scheduler/ReportRollupScheduler.java").read_text()
q={}
def constant(src,name):
    exp=re.search(r'\b'+name+r'\s*=\s*(.*?);',src,re.S).group(1)
    pieces=re.findall(r'"""(.*?)"""|"([^"\n]*)"|\b([A-Z][A-Z_]*)\b',exp,re.S)
    return "".join(a if a else b if b else q[c] for a,b,c in pieces)
q["VALID_OWNERSHIP"]=constant(scope,"VALID_OWNERSHIP")
for name in ["DAILY_WHERE","SCHEDULED_OWNER","SCHEDULED_TOWERS","SCHEDULED_ROWS","WRITE"]:
    q[name]=constant(source,name)
def sql(name):
    return re.sub(r"\bBINARY\s+","",q[name]).replace("FOR UPDATE","")
db=sqlite3.connect(":memory:")
db.executescript("""
CREATE TABLE tenants(id INTEGER PRIMARY KEY,client_code TEXT,status TEXT,deleted_at TEXT);
CREATE TABLE companies(id INTEGER PRIMARY KEY,tenant_id INTEGER,status TEXT,deleted_at TEXT);
CREATE TABLE branches(id INTEGER PRIMARY KEY,tenant_id INTEGER,company_id INTEGER,status TEXT,deleted_at TEXT);
CREATE TABLE client_location_master(id INTEGER PRIMARY KEY,client_code TEXT,location TEXT,is_active INTEGER,created_at TEXT,updated_at TEXT);
CREATE TABLE report_location_ownership(location_master_id INTEGER PRIMARY KEY,tenant_id INTEGER,company_id INTEGER,branch_id INTEGER,source_client_code TEXT,source_location TEXT,verified_from TEXT,config_active INTEGER,created_at TEXT,updated_at TEXT);
CREATE TABLE client_location_tower_master(id INTEGER PRIMARY KEY,client_code TEXT,location TEXT,tower TEXT,is_active INTEGER,created_at TEXT,updated_at TEXT);
CREATE TABLE report_daily_summary(id INTEGER PRIMARY KEY,client_code TEXT,location TEXT,employee_id TEXT,report_date TEXT,tower_counts_json TEXT,legacy_total INTEGER);
INSERT INTO tenants VALUES (1,'T1','ACTIVE',NULL),(2,'T2','ACTIVE',NULL);
INSERT INTO companies VALUES (10,1,'ACTIVE',NULL),(20,2,'ACTIVE',NULL);
INSERT INTO branches VALUES (100,1,10,'ACTIVE',NULL),(200,2,20,'ACTIVE',NULL);
INSERT INTO client_location_master VALUES
 (4,'T1','SITE',1,'2025-01-01','2025-01-01'),
 (5,'T2','SITE',1,'2025-01-01','2025-01-01'),
 (6,'T1','OTHER',1,'2025-01-01','2025-01-01');
INSERT INTO report_location_ownership VALUES
 (4,1,10,100,'T1','SITE','2025-01-02',1,'2025-01-01','2025-01-01'),
 (5,2,20,200,'T2','SITE','2025-01-02',1,'2025-01-01','2025-01-01');
INSERT INTO client_location_tower_master VALUES
 (8,'T1','SITE','Z',1,'2025-01-01','2025-01-01'),
 (9,'T1','SITE','OLD',0,'2025-01-01','2025-01-04'),
 (10,'T2','SITE','Z',1,'2025-01-01','2025-01-01'),
 (11,'T1','OTHER','Z',1,'2025-01-01','2025-01-01');
INSERT INTO report_daily_summary VALUES
 (21,'T1','SITE','E1','2025-01-03',NULL,99),
 (22,'T1','SITE','E2','2025-01-03',NULL,99),
 (23,'T2','SITE','E1','2025-01-03',NULL,88),
 (24,'T1','OTHER','E1','2025-01-03',NULL,77);
""")
p=dict(clientCode="T1", location="SITE", date="2025-01-03",towerLimit=101,employeeLimit=10001)
def run(name,**overrides): return db.execute(sql(name),p|overrides).fetchall()
assert run("SCHEDULED_OWNER")[0][:5]==(1,4,"SITE",10,100)
assert run("SCHEDULED_OWNER",clientCode="T2")[0][:5]==(2,5,"SITE",20,200)
assert run("SCHEDULED_OWNER",location="site")==[]
assert run("SCHEDULED_OWNER",location="OTHER")==[]
assert run("SCHEDULED_OWNER",date="2025-01-01")==[]
db.execute("UPDATE report_location_ownership SET config_active=0 WHERE location_master_id=4")
assert run("SCHEDULED_OWNER")==[]
db.execute("UPDATE report_location_ownership SET config_active=1 WHERE location_master_id=4")
db.execute("UPDATE branches SET status='INACTIVE' WHERE id=100")
assert run("SCHEDULED_OWNER")==[]
db.execute("UPDATE branches SET status='ACTIVE' WHERE id=100")
towers=run("SCHEDULED_TOWERS")
assert [t[:3] for t in towers]==[(8,"Z",1),(9,"OLD",0)]
assert towers[1][4] > p["date"], "Inactive changed tower must appear in metadata"
assert run("SCHEDULED_ROWS")==[(21,"E1",None),(22,"E2",None)]
run("WRITE",rowId=21,employeeId="E1",payload="new")
assert db.execute("SELECT tower_counts_json,legacy_total FROM report_daily_summary WHERE id=21").fetchone()==("new",99)
run("WRITE",rowId=23,employeeId="E1",payload="not allowed")
assert db.execute("SELECT tower_counts_json,legacy_total FROM report_daily_summary WHERE id=23").fetchone()==(None,88)
# Source boundary checks: only the recent scheduler path has a dynamic hook.
assert "safeBuild(clientCode, location, day, true)" in scheduler
assert "safeBuild(clientCode, location, day, false)" in scheduler
assert "buildInternal(clientCode, location, reportDate, false)" in legacy
assert legacy.index("dynamicRollup.captureScheduled") < legacy.index("rollupRepo.deleteExisting")
assert "Propagation.REQUIRES_NEW" in source
assert "r.payload() != null || !replacement.rowIds().contains(r.id())" in source
assert "plan.towerLabels().equals(prospectiveLabels" in source
print("PASS scheduled SQL exact source/hierarchy/active scope, inactive-tower timestamp inventory, replacement rows, payload-only update and scheduler-only source boundaries.")
