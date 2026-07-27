# P3 小说业务性能基线（V1 数据快照 · 2026-07-28）

> 目的：在数据量增长到需要优化前，**留一份 EXPLAIN ANALYZE 快照**作为对照基线。
> 复跑命令：见各小节 SQL 块。
> 数据量：`novel_project` = 7 行，`novel_event_log` = 6 行（少量，PG 自动选 seq scan 或小 index）。

---

## 1. 项目列表查询（LIKE OR 模糊匹配 + 分页）

**SQL**：
```sql
SELECT id, code, title, status
FROM novel_project
WHERE deleted = 0
  AND (code LIKE '%verify%' OR title LIKE '%verify%')
ORDER BY create_time DESC
LIMIT 10;
```

**执行计划（V1 快照）**：
```
Limit  (cost=8.17..8.18 rows=1 width=438) (actual time=0.048..0.049 rows=4 loops=1)
  ->  Sort  (cost=8.17..8.18 rows=1 width=438) (actual time=0.047..0.048 rows=4 loops=1)
        Sort Key: create_time DESC
        Sort Method: quicksort  Memory: 25kB
        ->  Index Scan using uk_novel_project_code_active on novel_project
              (cost=0.14..8.16 rows=1 width=438) (actual time=0.014..0.015 rows=4 loops=1)
              Filter: (((code)::text ~~ '%verify%'::text) OR ((title)::text ~~ '%verify%'::text))
              Rows Removed by Filter: 3
Planning Time: 0.869 ms
Execution Time: 0.075 ms
```

**关键观察**：
- ✅ 用上 `uk_novel_project_code_active`（partial unique index WHERE deleted=0 ON code）
- ⚠️ LIKE `'%xxx%'` 是前后模糊，B-Tree 不能命中 → Filter 阶段扫描
- V1 数据量 < 1k → **无瓶颈**

**优化触发线（V2）**：
- 当 `novel_project` > 10k 行 + LIKE 查询占 30%+ → 考虑：
  - 方案 A：加 `pg_trgm` extension + GIN 索引 `(code, title)`
  - 方案 B：搜索改前缀 `LIKE 'verify%'`（牺牲用户体验）
  - 方案 C：引入 Elasticsearch（重量级）

---

## 2. 项目详情（主键查询）

**SQL**：
```sql
SELECT * FROM novel_project WHERE id = 2081802021144891394;
```

**执行计划（V1 快照）**：
```
Index Scan using novel_project_pkey on novel_project
  (cost=0.14..8.16 rows=1 width=598) (actual time=0.074..0.075 rows=1 loops=1)
  Index Cond: (id = '2081802021144891394'::bigint)
Planning Time: 0.254 ms
Execution Time: 0.097 ms
```

**结论**：✅ 主键索引命中，执行 < 0.1ms，**无优化需要**。

---

## 3. 业务事件审计（按 project_id 查询）

**SQL**：
```sql
SELECT * FROM novel_event_log
WHERE project_id = 2081802021144891394
ORDER BY create_time DESC
LIMIT 20;
```

**执行计划（V1 快照）**：
```
Limit  (cost=8.17..8.18 rows=1 width=960) (actual time=0.137..0.138 rows=0 loops=1)
  ->  Sort  (cost=8.17..8.18 rows=1 width=960) (actual time=0.136..0.136 rows=0 loops=1)
        Sort Key: create_time DESC
        Sort Method: quicksort  Memory: 25kB
        ->  Index Scan using idx_novel_event_log_project_type on novel_event_log
              (cost=0.14..8.16 rows=1 width=960) (actual time=0.034..0.034 rows=0 loops=1)
              Index Cond: (project_id = '2081802021144891394'::bigint)
Planning Time: 1.704 ms
Execution Time: 0.262 ms
```

**关键观察**：
- ✅ 用上复合索引 `(project_id, event_type, create_time DESC)`
- ✅ 即使 project_id 没有事件也只扫 0 行（Index Cond 命中）
- 执行 < 0.3ms

---

## 4. 优化决策表

| 查询 | V1 性能 | V2 触发线 | 优先方案 |
|---|---|---|---|
| 项目 LIST（LIKE OR） | 0.075ms | 数据 > 10k | pg_trgm + GIN |
| 项目 DETAIL（主键） | 0.097ms | 无 | - |
| 审计 LOG（project_id） | 0.262ms | 数据 > 100k | 分区表（按月） |

**V1 阶段无需任何优化动作**。Day 3 数据量增长后重跑 EXPLAIN，按上表触发。

---

## 5. 复跑方式

```bash
docker exec pg-vector psql -U postgres -d novel_generator \
  -c "EXPLAIN ANALYZE <SQL 块>"
```

建议每跑一次 INSERT 数据 + EXPLAIN 后，把快照追加到本文档，按"v1-20260728" / "v2-20260XXX" 命名对照。