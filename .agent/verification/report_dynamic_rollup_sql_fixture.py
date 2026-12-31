"""Portable SQLite fixture of scoped read/coverage/page SQL. Not MariaDB certification."""
import pathlib, re, sqlite3, json
root = pathlib.Path(__file__).resolve().parents[2]
base = root / "Tamsen-Backend/src/main/java/com/tamsen/rfidreport/service"
scope = (base / "ReportLocationScopeService.java").read_text()
reader = (base / "ReportDynamicSummaryService.java").read_text()
producer = (base / "ReportDynamicRollupService.java").read_text()

def constant(src, name, previous):
    # Java string literals and text blocks; remove Java text-block indentation.
    expression = re.search(r'\b' + name + r'\s*=\s*(.*?);', src, re.S).group(1)
    pieces = re.findall(r'"""(.*?)"""|"([^"\n]*)"|\b([A-Z][A-Z_]*)\b', expression, re.S)
    return "".join(a if a else b if b else previous[c] for a,b,c in pieces)
q={}
for name in ("VALID_OWNERSHIP","SCOPE_PREDICATE"):
    q[name]=constant(scope,name,q)
for name in ("PERMITTED","SOURCE","COVERAGE","GROUPED","FILTERED","COUNT","PAGE"):
    q[name]=constant(reader,name,q)
for name in ("OWNED","RAW","DAILY_WHERE","DAILY","WRITE"):
    q[name]=constant(producer,name,q)

def sql(name):
    s=re.sub(r"\bBINARY\s+","",q[name])
    s=re.sub(r"CONVERT\(([^()]+) USING utf8\) COLLATE utf8_unicode_ci",r"\1",s)
    s=s.replace("CAST(:fromDate AS DATE)","date(:fromDate)").replace("DATE_ADD(business_date, INTERVAL 1 DAY)","date(business_date,'+1 day')")
    s=s.replace("AS CHAR)","AS TEXT)")
    return s
db=sqlite3.connect(":memory:")
db.create_function("JSON_UNQUOTE",1,lambda x: None if x is None else str(x))
def json_type(x):
    if x is None: return None
    if isinstance(x,int): return "INTEGER"
    if isinstance(x,float): return "DOUBLE"
    if isinstance(x,str):
        try:
            a=json.loads(x)
            if isinstance(a,dict): return "OBJECT"
            if isinstance(a,list): return "ARRAY"
        except (ValueError,TypeError): pass
        return "STRING"
    return None
db.create_function("JSON_TYPE",1,json_type)
db.create_function("GREATEST",2,max)
db.create_function("TIME_TO_SEC",1,lambda x: None if x is None else int(x))
db.executescript("""
CREATE TABLE tenants(id INTEGER PRIMARY KEY,client_code TEXT,status TEXT,deleted_at TEXT);
CREATE TABLE companies(id INTEGER PRIMARY KEY,tenant_id INTEGER,status TEXT,deleted_at TEXT);
CREATE TABLE branches(id INTEGER PRIMARY KEY,tenant_id INTEGER,company_id INTEGER,status TEXT,deleted_at TEXT);
CREATE TABLE client_location_master(id INTEGER PRIMARY KEY,client_code TEXT,location TEXT,is_active INTEGER);
CREATE TABLE report_location_ownership(location_master_id INTEGER PRIMARY KEY,tenant_id INTEGER,company_id INTEGER,branch_id INTEGER,source_client_code TEXT,source_location TEXT,verified_from TEXT,config_active INTEGER);
CREATE TABLE report_daily_summary(id INTEGER PRIMARY KEY,client_code TEXT,location TEXT,employee_id TEXT,report_date TEXT,tower_counts_json TEXT,legacy_total INTEGER);
CREATE TABLE main(client_code TEXT,location TEXT,employee_no TEXT,name TEXT,designation TEXT,tower TEXT,date TEXT,time_from_device TEXT);
INSERT INTO tenants VALUES (1,'T1','ACTIVE',NULL),(2,'T2','ACTIVE',NULL);
INSERT INTO companies VALUES (10,1,'ACTIVE',NULL),(11,1,'ACTIVE',NULL),(20,2,'ACTIVE',NULL);
INSERT INTO branches VALUES (100,1,10,'ACTIVE',NULL),(110,1,11,'ACTIVE',NULL),(200,2,20,'ACTIVE',NULL);
INSERT INTO client_location_master VALUES (1,'T1','Site A',1),(2,'T1','Site B',1),(3,'T2','Site A',1);
INSERT INTO report_location_ownership VALUES (1,1,10,100,'T1','Site A','2025-01-10',1),(2,1,11,110,'T1','Site B','2025-01-10',1),(3,2,20,200,'T2','Site A','2025-01-10',1);
INSERT INTO main VALUES ('T1','Site A','E1','Synthetic','NURSE','NORTH','2025-01-10','60'),
('T1','Site B','E1','Synthetic','NURSE','NORTH','2025-01-10','100'),
('T2','Site A','E1','Synthetic','NURSE','NORTH','2025-01-10','200'),
('T1','site a','E1','Synthetic','NURSE','NORTH','2025-01-10','300'),
('T1','Site A','E1','Synthetic','NURSE','NORTH','2025-01-11','400');
""")
def payload(loc,tenant,company,branch,day,batch,employees,counts,name="Synthetic"):
    total=sum(counts.values())
    return json.dumps(dict(version=1,tenantId=tenant,companyId=company,branchId=branch,
        locationId=loc,date=day,batch=batch,employeeCount=employees,preparedAt="2025-01-13T00:00:00Z",
        name=name,designation="NURSE",towerCounts=counts,towerLabels={k:"Tower "+str(k) for k in counts},
        total=total,expected=32,missing=max(32-total,0),raw=8))
def add(i,client,loc,emp,day,p):
    db.execute("INSERT INTO report_daily_summary VALUES (?,?,?,?,?,?,99)",(i,client,loc,emp,day,p))
d1="2025-01-10"; d2="2025-01-11"
add(1,"T1","Site A","E1",d1,payload(1,1,10,100,d1,"a",2,{"1":2,"2":0}))
add(2,"T1","Site A","E2",d1,payload(1,1,10,100,d1,"a",2,{"1":1,"2":3}))
add(3,"T1","Site A","E1",d2,payload(1,1,10,100,d2,"b",1,{"1":3,"2":1},"Synthetic Latest"))
add(4,"T1","Site B","E1",d1,payload(2,1,11,110,d1,"c",1,{"3":7}))
add(5,"T2","Site A","E1",d1,payload(3,2,20,200,d1,"d",1,{"4":20}))
add(6,"T1","Unmapped","E1",d1,None)
add(7,"T1","site a","E1",d1,None)
p=dict(tenantId=1,clientCode="T1",companyId=10,branchId=100,locationId=1,
       towerId=None,towerPath='$.towerCounts."0"',fromDate=d1,toDate=d1,
       employeeId="",employeeSearch="",prefix="%",limit=25,offset=0,date=d1,location="Site A",rawLimit=100)
def run(name,**overrides):
    params=p|overrides
    return db.execute(sql(name),params).fetchall()
assert run("COVERAGE")==[(1,1)]
assert run("COVERAGE",fromDate="2025-01-09")==[(2,1)]
assert run("COUNT")==[(2,)]
rows=run("PAGE")
assert rows[0][2]=="E1" and rows[0][6:]==(2,32,30,8),rows
assert run("PAGE",limit=1,offset=1)==[rows[1]]
assert run("COUNT",employeeId="E2")==[(1,)]
assert run("COUNT",employeeSearch="Synthetic",prefix="Synthetic%")==[(2,)]
assert run("COVERAGE",toDate=d2)==[(2,2)]
rows=run("PAGE",toDate=d2,employeeId="E1")
assert rows[0][3]=="Synthetic Latest" and rows[0][5:]==(2,6,64,58,16),rows
assert run("COVERAGE",locationId=None,companyId=None,branchId=None,toDate=d2)==[(4,3)]
assert run("COUNT",locationId=None,companyId=None,branchId=None)==[(3,)]
assert run("COVERAGE",locationId=2)==[(0,0)]
assert run("COUNT",locationId=2)==[(0,)]
assert run("COUNT",tenantId=2,clientCode="T2",companyId=20,branchId=200,locationId=3)==[(1,)]
assert run("COVERAGE",towerId=99,towerPath='$.towerCounts."99"')==[(1,0)]
assert run("PAGE",towerId=2,towerPath='$.towerCounts."2"',employeeId="E1")[0][6:]==(0,1,1,8)
assert run("OWNED")[0]==(1,"Site A",10,100)
assert run("RAW")==[("E1","Synthetic","NURSE","NORTH",60)],run("RAW")
assert len(run("DAILY"))==2
db.execute(sql("WRITE"),p|dict(payload="{}",rowId=1,employeeId="E1"))
assert run("COVERAGE")==[(1,0)]
assert db.execute("SELECT legacy_total FROM report_daily_summary WHERE id=1").fetchone()==(99,)
db.execute("UPDATE report_daily_summary SET tower_counts_json=? WHERE id=1",
           (payload(1,1,10,100,d1,"wrong-batch",2,{"1":2}),))
assert run("COVERAGE")==[(1,0)]
db.execute("DELETE FROM report_daily_summary WHERE id=1")
assert run("COVERAGE")==[(1,0)]
print("PASS dynamic rollup SQL: verified scope, same-client locations, exact source/one day, coverage gaps, batch integrity, count and page, selected tower, payload-only write.")
