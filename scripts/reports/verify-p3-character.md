# P3 Module Test Report - character

> Generated: 2026-08-01 01:41:57
> Module: character (P3 Day 3.5 / Option C)
> Total: 36  Passed: 36  Failed: 0  PassRate: 100%

## Environment

- DB: novel_generator @ pg-vector
- Java: Spring Boot 3.x @ localhost:8080
- Accounts: admin (SUPER_ADMIN) + auditor (AUDITOR read-only)
- LLM: not enabled (CRUD does not depend on LLM)

## Test Cases

| ID  | Section | Expected | Actual | Status |
|-----|---------|----------|--------|--------|
| A1 | A: HAPPY PATH | 0 | 0 | PASS |
| A2 | A: HAPPY PATH | 0 | 0 | PASS |
| A2.1 | A: HAPPY PATH | true | true | PASS |
| A3 | A: HAPPY PATH | 0 | 0 | PASS |
| A3.1 | A: HAPPY PATH | true | true | PASS |
| A4 | A: HAPPY PATH | 0 | 0 | PASS |
| A4.1 | A: HAPPY PATH | true | true | PASS |
| B1 | B: ERROR CODES | 6001 | 6001 | PASS |
| B2 | B: ERROR CODES | 6003 | 6003 | PASS |
| B3 | B: ERROR CODES | 6003 | 6003 | PASS |
| B4 | B: ERROR CODES | 6003 | 6003 | PASS |
| B5 | B: ERROR CODES | 2000 | 2000 | PASS |
| B6 | B: ERROR CODES | 2000 | 2000 | PASS |
| C1 | C: BUSINESS RULES | 0 | 0 | PASS |
| C1.1 | C: BUSINESS RULES | true | true | PASS |
| C2.1 | C: BUSINESS RULES | true | true | PASS |
| C3.1 | C: BUSINESS RULES | true | true | PASS |
| C4.1 | C: BUSINESS RULES | true | true | PASS |
| C4.2 | C: BUSINESS RULES | true | true | PASS |
| C5 | C: BUSINESS RULES | 2000 | 2000 | PASS |
| D1 | D: PERMISSION MATRIX | 0 | 0 | PASS |
| D2 | D: PERMISSION MATRIX | 0 | 0 | PASS |
| D3 | D: PERMISSION MATRIX | 1005 | 1005 | PASS |
| D4 | D: PERMISSION MATRIX | 1005 | 1005 | PASS |
| D5 | D: PERMISSION MATRIX | 1005 | 1005 | PASS |
| D6 | D: PERMISSION MATRIX | 1001 | 1001 | PASS |
| D7 | D: PERMISSION MATRIX | 1002 | 1002 | PASS |
| E1 | E: STATE MACHINE | 0 | 0 | PASS |
| E1.1 | E: STATE MACHINE | true | true | PASS |
| E2 | E: STATE MACHINE | 0 | 0 | PASS |
| E3 | E: STATE MACHINE | 0 | 0 | PASS |
| E3.1 | E: STATE MACHINE | true | true | PASS |
| F1 | F: SOFT DELETE | 0 | 0 | PASS |
| F2 | F: SOFT DELETE | 6003 | 6003 | PASS |
| G1 | G: DB STATE | true | true | PASS |
| G2 | G: DB STATE | true | true | PASS |

## Business Rules

- [OK] character.isAlive defaults to 1 (C1.1)
- [OK] character.status defaults to 0 DRAFT (C2.1)
- [OK] createdBy/updatedBy auto-filled by AuditMetaObjectHandler (C3.1)
- [OK] createTime/updateTime auto-filled by PG trigger + MP (C4.x)
- [OK] name field @Size(max=128) validation works (C5)

## Permission Matrix

| Endpoint     | admin      | auditor    | no token   | invalid token |
|--------------|------------|------------|------------|---------------|
| GET list     | OK (D1)    | OK (D2)    | 1001 (D6)  | 1002 (D7)     |
| GET by id    | OK (A2)    | OK (D2)    | -          | -             |
| POST create  | OK (A1)    | 1005 (D3)  | -          | -             |
| PUT update   | OK (A4)    | 1005 (D4)  | -          | -             |
| DELETE       | OK (F1)    | 1005 (D5)  | -          | -             |

## State Machine

| Transition     | Path                  | Result |
|----------------|-----------------------|--------|
| 0 -> 1         | DRAFT -> ACTIVE       | OK (E1) |
| 1 -> 3         | ACTIVE -> REVIEWED    | OK (E2) |
| isAlive 1 -> 0 | death                 | OK (E3) |

## Database State

- novel_character: [OK] (actual=1, expected 1)
- novel_event_log: [OK] (actual=7 novel_character audit entries, @AuditEvent aspect works)

## Key Findings

1. Optimistic lock auto-enabled: PUT without version works (MP reads version from DB)
2. Soft delete auto: DELETE does not physically delete; loadOrThrow(id) returns null due to deleted=0 filter -> 6003
3. Permission hard-cut: @RequiresPermission + PermissionAspect auto-blocks auditor writes
4. HTTP 200 + body.code: unauth/forbidden return HTTP 200 + body.code (1001/1002/1005), not HTTP 401/403
5. PermissionAspect in-memory cache: role-perms loaded once at @PostConstruct; SQL apply requires restart or reload()

## Failed Cases

_none_

## Logs

Full log: e:/Program/JavaGuide/Codes/novel-generator/novel-generator/scripts/reports/.verify-p3-character.out

## Next

- T1-pm: verify-p3-outline.ps1 (same pattern)
- T1-pm: verify-p3-project.ps1 (5 CRUD endpoints)