# P3 Module Test Report - outline

> Generated: 2026-08-01 02:04:10
> Module: outline CRUD (P3 Day 3.5 / Option C)
> Total: 38  Passed: 38  Failed: 0  PassRate: 100%

## Environment

- DB: novel_generator @ pg-vector
- Java: Spring Boot 3.x @ localhost:8080
- Accounts: admin (SUPER_ADMIN) + auditor (AUDITOR read-only)
- LLM: not enabled (CRUD does not depend on LLM)

## Test Cases

| ID  | Section | Expected | Actual | Status |
|-----|---------|----------|--------|--------|
| A0 | A | 0 | 0 | PASS |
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
| B1 | B | 6004 | 6004 | PASS |
| B2 | B | 6001 | 6001 | PASS |
| B3 | B | 2000 | 2000 | PASS |
| B4 | B | 2000 | 2000 | PASS |
| B5 | B | 2000 | 2000 | PASS |
| C1 | C | 0 | 0 | PASS |
| C1.1 | C | TRUE | TRUE | PASS |
| C2.1 | C | TRUE | TRUE | PASS |
| C3.1 | C | TRUE | TRUE | PASS |
| C4.1 | C | TRUE | TRUE | PASS |
| C5 | C | 2000 | 2000 | PASS |
| D1 | D | 0 | 0 | PASS |
| D2 | D | 1005 | 1005 | PASS |
| D3 | D | 1005 | 1005 | PASS |
| D4 | D | 1005 | 1005 | PASS |
| D5 | D | 1001 | 1001 | PASS |
| D6 | D | 1002 | 1002 | PASS |
| E1 | E | 0 | 0 | PASS |
| E2 | E | 0 | 0 | PASS |
| E3 | E | 0 | 0 | PASS |
| E4 | E | 6201 | 6201 | PASS |
| F1 | F | 0 | 0 | PASS |
| F2 | F | 6004 | 6004 | PASS |
| F3 | F | 6004 | 6004 | PASS |
| G1 | G | TRUE | TRUE | PASS |
| G2 | G | TRUE | TRUE | PASS |

## Business Rules

- [OK] outline.structureType defaults to 'tree' (C1.1)
- [OK] outline.versionTag defaults to 'v1' (C2.1)
- [OK] outline.status defaults to 0 DRAFT (C3.1)
- [OK] outline.totalChapters defaults to >0 (C4.1)
- [OK] totalChapters < 1 rejected (2000) (C5)
- [OK] structureType pattern (tree|flat) enforced (B5)

## Permission Matrix

| Endpoint     | admin      | auditor    | no token   | invalid token |
|--------------|------------|------------|------------|---------------|
| GET list     | OK (A3)    | OK (D1)    | 1001 (D5)  | 1002 (D6)     |
| GET by id    | OK (A2)    | OK (D1)    | -          | -             |
| POST create  | OK (A1/A6) | 1005 (D2)  | -          | -             |
| PUT update   | OK (A4)    | 1005 (D3)  | -          | -             |
| DELETE       | OK (F1)    | 1005 (D4)  | -          | -             |

## State Machine

| Transition | Path                       | Result      |
|------------|----------------------------|-------------|
| 0 -> 1     | DRAFT -> GENERATING        | OK (E1)     |
| 1 -> 2     | GENERATING -> GENERATED    | OK (E2)     |
| 2 -> 3     | GENERATED -> PROOFREAD     | OK (E3)     |
| 0 -> 4     | DRAFT -> PUBLISHED (skip)  | 6201 (E4)   |

## Database State

- novel_outline: [OK] (actual=2 rows, expected 2 after soft-delete outlineId2)
- novel_event_log: [OK] (actual=18 novel_outline audit entries, @AuditEvent aspect works)

## Key Findings

1. Outline depends on novel_project (FK enforced by Service layer loadOrThrow, not DB FK)
2. Soft delete + state machine combination: status=4 (PUBLISHED) blocks delete (6302)
3. structureType pattern enforced at @Valid level (tree|flat only)
4. defaultId status=0, outlineId2 status=3 (after E1-E3), then soft-deleted
5. Event log captures 4+ entries (CREATED, UPDATED, STATUS CHANGES, DELETED) via @AuditEvent

## Failed Cases

_none_

## Logs

Full log: e:/Program/JavaGuide/Codes/novel-generator/novel-generator/scripts/reports/.verify-p3-outline.out

## Next

- T1-pm: verify-p3-project.ps1 (5 CRUD endpoints, similar pattern)
- T2: verify-p3-chapter.ps1 + verify-p3-chapter-outline.ps1