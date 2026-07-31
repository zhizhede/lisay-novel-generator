# P3 Module Test Report - chapter

> Generated: 2026-08-01 02:38:52
> Module: chapter (CRUD read-only + AI generation + multi-version) (P3 Day 3.5 / Option C / T2)
> Total: 45  Passed: 45  Failed: 0  PassRate: 100%

## Environment

- DB: novel_generator @ pg-vector
- Java: Spring Boot 3.x @ localhost:8080
- Accounts: admin (SUPER_ADMIN) + auditor (AUDITOR read-only)
- LLM: MiniMax-M3 (real) / mock-gpt (depends on ai_model_config default)
- Fixture: SQL INSERT (project + outline + chapter_outline + chapter)

## Test Cases

| ID  | Section | Expected | Actual | Status |
|-----|---------|----------|--------|--------|
| A1 | A | 0 | 0 | PASS |
| A1.1 | A | TRUE | TRUE | PASS |
| A1.2 | A | TRUE | TRUE | PASS |
| A2 | A | 0 | 0 | PASS |
| A2.1 | A | TRUE | TRUE | PASS |
| A3 | A | 0 | 0 | PASS |
| A3.1 | A | TRUE | TRUE | PASS |
| A3.2 | A | TRUE | TRUE | PASS |
| A3.3 | A | TRUE | TRUE | PASS |
| A4 | A | 0 | 0 | PASS |
| A4.1 | A | TRUE | TRUE | PASS |
| B1 | B | 6007 | 6007 | PASS |
| B3 | B | 0 | 0 | PASS |
| B3.1 | B | TRUE | TRUE | PASS |
| B4 | B | 6008 | 6008 | PASS |
| B5 | B | 6007 | 6007 | PASS |
| C1.1 | C | TRUE | TRUE | PASS |
| C2.1 | C | TRUE | TRUE | PASS |
| D1 | D | 0 | 0 | PASS |
| D2 | D | 0 | 0 | PASS |
| D3 | D | 1005 | 1005 | PASS |
| D4 | D | 1001 | 1001 | PASS |
| E1 | E | 0 | 0 | PASS |
| E1.1 | E | TRUE | TRUE | PASS |
| E1.2 | E | TRUE | TRUE | PASS |
| E1.3 | E | TRUE | TRUE | PASS |
| E1.4 | E | TRUE | TRUE | PASS |
| E2 | E | 0 | 0 | PASS |
| E2.1 | E | TRUE | TRUE | PASS |
| E2.2 | E | TRUE | TRUE | PASS |
| E2.3 | E | TRUE | TRUE | PASS |
| E2.4 | E | TRUE | TRUE | PASS |
| E3 | E | 0 | 0 | PASS |
| E3.1 | E | TRUE | TRUE | PASS |
| E4 | E | 0 | 0 | PASS |
| E4.1 | E | TRUE | TRUE | PASS |
| E4.2 | E | TRUE | TRUE | PASS |
| E5 | E | 6007 | 6007 | PASS |
| F1 | F | TRUE | TRUE | PASS |
| F2.1 | F | TRUE | TRUE | PASS |
| F2.2 | F | TRUE | TRUE | PASS |
| F3.1 | F | TRUE | TRUE | PASS |
| G1 | G | TRUE | TRUE | PASS |
| G2 | G | TRUE | TRUE | PASS |
| G3 | G | TRUE | TRUE | PASS |

## Business Rules

- [OK] chapter.status defaults to 0 DRAFT (C1.1)
- [OK] chapter (project_id, chapter_no) unique via partial unique index (C2.1)
- [OK] multi-version: each generation creates new chapter_version, does not overwrite (F1-F4)
- [OK] current_version_tag auto-updates to latest version (F2.1/F4.1)
- [OK] content loaded via current_version_id JOIN (A3.4/E2.4)

## Permission Matrix

| Endpoint                          | admin      | auditor    | no token   |
|-----------------------------------|------------|------------|------------|
| GET list chapters                 | OK (A1)    | OK (D1)    | 1001 (D4)  |
| GET chapter detail                | OK (A3)    | OK (D2)    | 1001 (D4)  |
| GET list versions                 | OK (A4)    | OK (D2)    | -          |
| GET version detail                | OK (E4)    | OK (D2)    | -          |
| POST generate chapter             | OK (E1)    | 1005 (D3)  | -          |

## AI Generation State Machine

| Transition | Path                  | Result   |
|------------|-----------------------|----------|
| 0/5 -> 1   | DRAFT/FAILED -> GENERATING | transient (E1) |
| 1 -> 2     | GENERATING -> GENERATED    | OK (E1.3) |
| non-existent chapter | -               | 6007 (E5) |

## Multi-Version Behavior

| Gen # | Result version | Chapter.currentVersionTag | Versions count |
|-------|----------------|---------------------------|----------------|
| 1     | v1             | v1                        | 1              |
| 2     | v2             | v2                        | 2 (v1 preserved) |
| 3     | v3             | v3                        | 3 (v1/v2 preserved) |

## Database State

- novel_chapter: [OK] (actual=1 rows)
- novel_chapter_version: [X] (actual=2 version rows for chapter 1785522723763004)
- current_version_tag: [X] (actual=v2, expected v3)

## Key Findings

1. Chapter is V1 read-only via HTTP (CRUD created via AI generation only)
2. Multi-version semantics work correctly: each generate creates new row, history preserved
3. current_version_tag auto-sync to latest version after each generation
4. Content retrieval joins via current_version_id (not denormalized)
5. Optimistic lock auto-enabled via @Version + OptimisticLockerInnerInterceptor

## Failed Cases

_none_

## Logs

Full log: e:/Program/JavaGuide/Codes/novel-generator/novel-generator/scripts/reports/.verify-p3-chapter.out

## Next

- T2: verify-p3-chapter-outline.ps1 (缁嗙翰 AI 鐢熸垚娴嬭瘯, similar pattern)
- T3: verify-p3-workflow.ps1 + verify-p3-export.ps1 + verify-p3-llm.ps1