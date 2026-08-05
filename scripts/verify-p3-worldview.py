#!/usr/bin/env python3
# verify-p3-worldview.py
# Validates P3 worldview module: 8 novel_world* tables + BaseAuditEntity cols +
# partial unique index + GIN indexes + update_time triggers + CRUD
import os, subprocess, tempfile, time
from datetime import datetime

CONTAINER = "pg-vector"
DB = "novel_generator"
USER = "postgres"

def run_psql(sql):
    proc = subprocess.run(
        ["docker", "exec", "-i", CONTAINER, "bash", "-c",
         "cat > /tmp/_vwv.sql && psql -U " + USER + " -d " + DB + " -tA -f /tmp/_vwv.sql"],
        input=sql.encode("utf-8"), capture_output=True, timeout=60
    )
    return proc.stdout.decode("utf-8", errors="replace").strip(), proc.stderr.decode("utf-8", errors="replace").strip(), proc.returncode

results = []
def add(name, ok, detail):
    results.append({"name": name, "pass": ok, "detail": detail})
    print(("[PASS] " if ok else "[FAIL] ") + name + " :: " + detail[:200])

print("=== verify-p3-worldview start ===")
TABLES = ["novel_worldbuilding","novel_world_time","novel_world_location","novel_world_rules","novel_world_organizations","novel_world_power_system","novel_world_races","novel_world_artifacts"]
print("[Step 1] Table existence")
for t in TABLES:
    out, err, code = run_psql("SELECT to_regclass('public." + t + "');")
    ok = bool(out) and code == 0
    add("table_exists_" + t, ok, "regclass=" + out)

print("[Step 2] BaseAuditEntity 6 cols + version")
BASE = ["create_time","update_time","deleted","created_by","updated_by","version"]
for t in TABLES:
    sql = "SELECT string_agg(column_name, ',' ORDER BY column_name) FROM information_schema.columns WHERE table_schema='public' AND table_name='" + t + "';"
    out, err, code = run_psql(sql)
    cols = "," + (out or "") + ","
    present = [c for c in BASE if ("," + c + ",") in cols]
    missing = [c for c in BASE if c not in present]
    ok = not missing
    add("base_cols_" + t, ok, "present=" + str(present) + " missing=" + str(missing))

print("[Step 3] partial unique index uk_novel_worldbuilding_project_version")
out, err, code = run_psql("SELECT indexdef FROM pg_indexes WHERE schemaname='public' AND indexname='uk_novel_worldbuilding_project_version';")
ok = "WHERE (deleted = 0)" in out
add("partial_unique_worldbuilding", ok, out[:200])

print("[Step 4] GIN indexes")
for name in ["idx_novel_world_power_tier_gin","idx_novel_world_races_traits_gin","idx_novel_world_time_key_events_gin"]:
    out, err, code = run_psql("SELECT indexdef FROM pg_indexes WHERE schemaname='public' AND indexname='" + name + "';")
    ok = "USING gin" in out
    add("gin_" + name, ok, out[:200])

print("[Step 5] Triggers (init-105: 1 set_update_time BEFORE UPDATE per world_* table)")
out, err, code = run_psql("SELECT event_object_table || '|' || trigger_name || '|' || event_manipulation FROM information_schema.triggers WHERE event_object_schema='public' AND event_object_table LIKE 'novel_world%' ORDER BY event_object_table, trigger_name;")
lines = [l for l in out.split(chr(10)) if l.strip()]
n = len(lines)
add("worldview_triggers_count", n >= 8, "found=" + str(n) + " triggers (expect 8: 1 per world_* table)")
for t in TABLES:
    cnt = sum(1 for l in lines if l.startswith(t + "|"))
    add("trigger_" + t, cnt >= 1, "triggers=" + str(cnt) + " (set_update_time BEFORE UPDATE)")

print("[Step 6] CRUD")
run_psql("DELETE FROM novel_world_time WHERE id IN (2083000000000000201, 2083000000000000299);")
run_psql("DELETE FROM novel_worldbuilding WHERE id IN (2083000000000000200, 2083000000000000299);")

ins_wb = "INSERT INTO novel_worldbuilding (id, project_id, summary, version_tag, status, create_time, update_time, created_by, updated_by, deleted, version) VALUES (2083000000000000200, 1, 'verify-p3-worldview test world', 'verify-v1', 1, NOW(), NOW(), 1, 1, 0, 0) ON CONFLICT (id) DO UPDATE SET summary = EXCLUDED.summary;"
out, err, code = run_psql(ins_wb)
add("insert_worldbuilding", code == 0, "err=" + err[:150])

ins_time = "INSERT INTO novel_world_time (id, project_id, worldbuilding_id, era_name, start_year, end_year, key_events, status, create_time, update_time, created_by, updated_by, deleted, version) VALUES (2083000000000000201, 1, 2083000000000000200, 'AncientEra', '1000BC', '500BC', '{\"key\":\"value\"}'::jsonb, 1, NOW(), NOW(), 1, 1, 0, 0);"
out, err, code = run_psql(ins_time)
add("insert_world_time", code == 0, "err=" + err[:150])

out, err, code = run_psql("SELECT COUNT(*) FROM novel_world_time WHERE id = 2083000000000000201 AND deleted = 0;")
ok = out.strip() == "1"
add("select_world_time", ok, "count=" + out.strip())

old_t_out, _, _ = run_psql("SELECT extract(epoch FROM update_time)::bigint FROM novel_world_time WHERE id=2083000000000000201;")
time.sleep(1)
run_psql("UPDATE novel_world_time SET status = 2 WHERE id = 2083000000000000201;")
new_t_out, _, _ = run_psql("SELECT extract(epoch FROM update_time)::bigint FROM novel_world_time WHERE id=2083000000000000201;")
ok = int(new_t_out.strip() or 0) > int(old_t_out.strip() or 0)
add("update_trigger_works", ok, "old=" + old_t_out.strip() + " new=" + new_t_out.strip())

run_psql("UPDATE novel_world_time SET deleted = 1 WHERE id = 2083000000000000201;")
out, err, code = run_psql("SELECT COUNT(*) FROM novel_world_time WHERE id = 2083000000000000201 AND deleted = 0;")
ok = out.strip() == "0"
add("soft_delete_filter", ok, "count(deleted=0)=" + out.strip())

print("[Step 7] uk_worldbuilding blocks duplicate (project_id, version_tag)")
dup = "INSERT INTO novel_worldbuilding (id, project_id, summary, version_tag, status, create_time, update_time, created_by, updated_by, deleted, version) VALUES (2083000000000000299, 1, 'dup', 'verify-v1', 1, NOW(), NOW(), 1, 1, 0, 0);"
out, err, code = run_psql(dup)
ok = "duplicate key" in err or "unique constraint" in err
add("uk_blocks_duplicate", ok, "err=" + err[:150])

run_psql("DELETE FROM novel_world_time WHERE id IN (2083000000000000201, 2083000000000000299);")
run_psql("DELETE FROM novel_worldbuilding WHERE id IN (2083000000000000200, 2083000000000000299);")

total = len(results)
pass_n = sum(1 for r in results if r["pass"])
fail_n = total - pass_n
print("=== verify-p3-worldview done ===")
print("PASS=" + str(pass_n) + " FAIL=" + str(fail_n) + " TOTAL=" + str(total))

report_dir = os.path.join(os.path.dirname(os.path.abspath(__file__)), "reports")
os.makedirs(report_dir, exist_ok=True)
report_path = os.path.join(report_dir, "verify-p3-worldview.md")
with open(report_path, "w", encoding="utf-8") as f:
    f.write("# verify-p3-worldview Report\n\n")
    f.write("- Run time: " + datetime.now().strftime("%Y-%m-%d %H:%M:%S") + "\n")
    f.write("- Total: " + str(total) + " | PASS: " + str(pass_n) + " | FAIL: " + str(fail_n) + "\n\n")
    f.write("| # | Step | Result | Detail |\n|---|------|--------|--------|\n")
    for i, r in enumerate(results, 1):
        tag = "PASS" if r["pass"] else "FAIL"
        det = r["detail"].replace("|", "\\|").replace(chr(10), " ")
        f.write("| " + str(i) + " | " + r["name"] + " | " + tag + " | " + det + " |\n")
    f.write("\n## Summary\n\n")
    f.write(("All checks passed.\n" if fail_n == 0 else ("**" + str(fail_n) + " checks failed.**\n")))
print("Report: " + report_path)
exit(fail_n)
