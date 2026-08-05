# P3 Module Test Report - project

> Generated: 2026-08-02 06:20:21
> Module: project CRUD (P3 Day 3.5 / Option C)
> Total: 40  Passed: 40  Failed: 0  PassRate: 100%

## Environment

- DB: novel_generator @ pg-vector
- Java: Spring Boot 3.x @ localhost:8080
- Accounts: admin (SUPER_ADMIN) + auditor (AUDITOR read-only)
- LLM: not enabled (CRUD does not depend on LLM)

## Test Cases

| ID  | Section | Expected | Actual | Status |
|-----|---------|----------|--------|--------|
| A1 | A | 0 | 0 | PASS |
| A2 | A | 0 | 0 | PASS |
| A2.1 | A | TRUE | TRUE | PASS |
| A2.2 | A | TRUE | TRUE | PASS |
| A2.3 | A | TRUE | TRUE | PASS |
| A3 | A | 0 | 0 | PASS |
| A3.1 | A | TRUE | TRUE | PASS |
| A4 | A | 0 | 0 | PASS |
| A5.1 | A | TRUE | TRUE | PASS |
| A5.2 | A | TRUE | TRUE | PASS |
| A6 | A | 0 | 0 | PASS |
| A6.1 | A | TRUE | TRUE | PASS |
| A7 | A | 0 | 0 | PASS |
| B1 | B | 6001 | 6001 | PASS |
| B2 | B | 2002 | 2002 | PASS |
| B3 | B | 2000 | 2000 | PASS |
| B4 | B | 2000 | 2000 | PASS |
| B5 | B | 2000 | 2000 | PASS |
| B6 | B | 2000 | 2000 | PASS |
| C1.1 | C | TRUE | TRUE | PASS |
| C3 | C | 0 | 0 | PASS |
| C4 | C | 0 | 0 | PASS |
| C5.1 | C | TRUE | TRUE | PASS |
| D1 | D | 0 | 0 | PASS |
| D2 | D | 1005 | 1005 | PASS |
| D3 | D | 1005 | 1005 | PASS |
| D4 | D | 1005 | 1005 | PASS |
| D5 | D | 1001 | 1001 | PASS |
| D6 | D | 1002 | 1002 | PASS |
| E1 | E | 0 | 0 | PASS |
| E2 | E | 0 | 0 | PASS |
| E3 | E | 0 | 0 | PASS |
| E4 | E | 0 | 0 | PASS |
| E5 | E | 6201 | 6201 | PASS |
| F1 | F | 6302 | 6302 | PASS |
| F2 | F | 0 | 0 | PASS |
| F3 | F | 6001 | 6001 | PASS |
| F4 | F | 6001 | 6001 | PASS |
| G1 | G | TRUE | TRUE | PASS |
| G2 | G | TRUE | TRUE | PASS |

## Business Rules

- [OK] project.status defaults to 0 DRAFT (C1.1)
- [OK] project.code unique via partial unique index WHERE deleted=0 (B2/C2)
- [OK] optimistic lock auto-enabled: PUT without version works (C3)
- [OK] description is optional (C4)
- [OK] styleGuideId is optional (default null) (C5)
- [OK] code pattern enforcement (^[a-zA-Z0-9_-]+\$) (B5)

## Permission Matrix

| Endpoint     | admin      | auditor    | no token   | invalid token |
|--------------|------------|------------|------------|---------------|
| GET list     | OK (A3/A6) | OK (D1)    | 1001 (D5)  | 1002 (D6)     |
| GET by id    | OK (A2)    | OK (D1)    | -          | -             |
| POST create  | OK (A1/A7) | 1005 (D2)  | -          | -             |
| PUT update   | OK (A4)    | 1005 (D3)  | -          | -             |
| DELETE       | OK (F2)    | 1005 (D4)  | -          | -             |

## State Machine

| Transition | Path                       | Result      |
|------------|----------------------------|-------------|
| 0 -> 1     | DRAFT -> GENERATING        | OK (E1)     |
| 1 -> 2     | GENERATING -> GENERATED    | OK (E2)     |
| 2 -> 3     | GENERATED -> PROOFREAD     | OK (E3)     |
| 3 -> 4     | PROOFREAD -> PUBLISHED     | OK (E4)     |
| 0 -> 4     | DRAFT -> PUBLISHED (skip)  | 6201 (E5)   |

## Soft Delete & Lock Rules

| Scenario                         | Result     |
|----------------------------------|------------|
| Delete published project         | 6302 (F1)  |
| Delete non-published project     | OK (F2)    |
| Get soft-deleted project         | 6001 (F3)  |
| Delete non-existent project      | 6001 (F4)  |

## Database State

- novel_project: [OK] (actual=3 rows, noDescId soft-deleted)
- novel_event_log: [OK] (actual=11 novel_project audit entries)

## Key Findings

1. project.code 鍞竴鎬х敱 partial unique index WHERE deleted=0 淇濊瘉 (DB 灞? + Service 灞傛崟鑾?DuplicateKeyException 杞?2002
2. Published 鐘舵€?(status=4) 閿?delete -> 6302 NOVEL_CHAPTER_PUBLISHED_LOCKED
3. 鐘舵€佹満 ALLOWED_TRANSITIONS 宸插氨浣?(涓?outline 淇湡 bug 鍚庝竴鑷?
4. 涔愯閿佽嚜鍔ㄤ粠 DB 璇?version 鍐欏叆 SQL WHERE 鏉′欢 (PUT 涓嶉渶瑕佷紶 version)
5. @AuditEvent 鑷姩鍐?novel_event_log (4+ 鏉? CREATED, UPDATED, STATUS CHANGED, DELETED ATTEMPT/REJECTED)

## Failed Cases

_none_

## Logs

Full log: e:/Program/JavaGuide/Codes/novel-generator/novel-generator/scripts/reports/.verify-p3-project.out

## Next

- T2: verify-p3-chapter.ps1 (chapter CRUD + AI generation, ~2h)
- T2: verify-p3-chapter-outline.ps1 (chapter-outline AI generation, ~1h)
- T3: verify-p3-workflow.ps1 + verify-p3-export.ps1 + verify-p3-llm.ps1