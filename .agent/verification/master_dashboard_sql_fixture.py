"""Portable smoke test of global performance CTEs, not a MariaDB integration test.
Run from repository root: python .agent/verification/master_dashboard_sql_fixture.py
Only synthetic, in-memory data; no connections to application DB.
"""
import re
import sqlite3
from pathlib import Path

root = Path(__file__).resolve().parents[2]
source = (root / "Tamsen-Backend/src/main/java/com/tamsen/rfidreport/service/"
                  "MasterDashboardPerformanceService.java").read_text(encoding="utf-8")


def sql_block(name):
    return re.search(r'static final String ' + name + r' = """\n(.*?)"""', source, re.S).group(1)


base = sql_block("BASE").replace(":clients", ":clientA,:clientB")
top = re.search(r'String TOP_FILTER = "([^"]+)"', source).group(1)
low = re.search(r'String LOW_FILTER = "([^"]+)"', source).group(1)
db = sqlite3.connect(":memory:")
db.row_factory = sqlite3.Row
db.create_function("LEAST", 2, min)
db.execute("""CREATE TABLE performance_daily(
    id INTEGER PRIMARY KEY, client_code TEXT, employee_no TEXT, name TEXT, designation TEXT,
    location TEXT, actual_punch INTEGER, present_flag INTEGER, expected_punch INTEGER,
    interval_minutes INTEGER, performance_date TEXT)""")
rows = [
    ("TEST-A", "E1", "Alex A", "Nurse", "SITE-X", 8, 1, 10, 30, "2026-05-01"),
    ("TEST-A", "E1", "Alex A", "Nurse", "SITE-X", 8, 1, 10, 30, "2026-05-02"),
    ("TEST-B", "E1", "Alex B", "Nurse", "SITE-X", 4, 1, 10, 30, "2026-05-01"),
    ("TEST-B", "E1", "Alex B", "Nurse", "SITE-X", 4, 1, 10, 30, "2026-05-02"),
    ("TEST-B", "E2", "Other B", "Nurse", "SITE-Y", 1, 1, 10, 30, "2026-05-01"),
    ("TEST-A", "E3", "Out staff", "OUT-SOURCE", "SITE-X", 10, 1, 10, 30, "2026-05-01"),
    ("INACTIVE", "E1", "Excluded", "Nurse", "SITE-X", 100, 1, 10, 30, "2026-05-01"),
    ("TEST-A", "E4", "Outside date", "Nurse", "SITE-X", 100, 1, 10, 30, "2026-04-30"),
    ("TEST-A", "E5", "No punch", "Care", "SITE-X", 0, 0, 0, 30, "2026-05-01"),
]
db.executemany("""INSERT INTO performance_daily(client_code,employee_no,name,designation,
    location,actual_punch,present_flag,expected_punch,interval_minutes,performance_date)
    VALUES(?,?,?,?,?,?,?,?,?,?)""", rows)
params = dict(clientA="TEST-A", clientB="TEST-B", fromDate="2026-05-01", toDate="2026-05-02",
              location=None, windowDays=2, limit=1, offset=0)


def query(sql, **kwargs):
    return [dict(row) for row in db.execute(sql, dict(params, **kwargs))]


def staff(filt, **kwargs):
    order = "DESC" if filt == top else "ASC"
    return query(base + " SELECT * FROM scored" + filt + " ORDER BY score " + order
                 + ", LOWER(name), name, client_code, employee_no LIMIT :limit OFFSET :offset", **kwargs)


assert [(x["client_code"], x["employee_no"], x["score"]) for x in staff(top)] == [
    ("TEST-A", "E1", 80.0)]
assert [(x["client_code"], x["employee_no"], x["score"]) for x in staff(top, offset=1)] == [
    ("TEST-B", "E1", 40.0)]
assert staff(top, offset=2) == []
assert [(x["employee_no"], x["score"]) for x in staff(low, limit=10)] == [("E5", 0.0), ("E2", 5.0)]
assert [x["employee_no"] for x in staff(low, location="SITE-X", limit=10)] == ["E5"]
summary = query(base + sql_block("STAFF_SUMMARY") + top)[0]
assert summary["total_employees"] == 2 and summary["compliant"] == 1 and summary["avg_score"] == 60
roles = query(base + sql_block("ROLES") + sql_block("ROLE_PAGE"), limit=10)
assert roles[0]["designation"] == "NURSE" and roles[0]["total_employees"] == 3 and roles[0]["compliant"] == 1
assert any(x["designation"] == "OUT SOURCE" and x["compliant"] == 1 for x in roles)
summary = query(base + sql_block("ROLE_SUMMARY"))[0]
assert summary["role_count"] == 3 and summary["total_employees"] == 5 and summary["compliant"] == 2
assert query(base + sql_block("ROLE_SUMMARY"), location="NONE")[0]["total_employees"] == 0
db.close()
print("PASS: 10 SQLite query assertions; MariaDB/Spring integration still required.")
