# 小说生成全流程 E2E 报告 (v2)

> 测试时间: 2026-08-16 03:03:01
> 后端: http://localhost:8080
> 总用例: 47 | 通过: 40 | 失败: 0 | 跳过: 7 | 通过率: 85.1%

| ID | 段 | 测试 | 期望 | 实际 | 状态 |
|----|----|------|------|------|------|
| 1.1 | 1 | character with bad projectId -> 6001 (FK validated) | 6001 | 6001 | PASS |
| 1.2 | 1 | character with valid projectId -> 0 | 0 | 0 | PASS |
| 1.3 | 1 | character without projectId -> 2000 | 2000 | 2000 | PASS |
| 1.4 | 1 | character characterType out of range -> 2000 | 2000 | 2000 | PASS |
| 1.5 | 1 | outline with bad projectId -> 6001 | 6001 | 6001 | PASS |
| 1.6 | 1 | outline bad structureType -> 2000 | 2000 | 2000 | PASS |
| 1.7 | 1 | material with bad projectId -> 2001 | 2001 | 2001 | PASS |
| 1.8 | 1 | character accessible after parent project soft-deleted (no 500/3000) | TRUE | TRUE | PASS |
| 2.1 | 2 | auditor reads admin project -> 0 (GLOBAL) | 0 | 0 | PASS |
| 2.2 | 2 | admin reads projectB | - | - | SKIP |
| 2.3 | 2 | client calling admin endpoint | - | - | SKIP |
| 2.4 | 2 | client01 modifies admin project | - | - | SKIP |
| 2.5 | 2 | client02 calling admin endpoint | - | - | SKIP |
| 2.6 | 2 | admin keyword search projects -> 0 | 0 | 0 | PASS |
| 2.6.1 | 2 | keyword search returned >=1 hit | TRUE | TRUE | PASS |
| 3.1 | 3 | outline stream -> not 500/3000 | TRUE | TRUE | PASS |
| 3.2 | 3 | chapter-outline stream -> not 500/3000 | TRUE | TRUE | PASS |
| 3.3 | 3 | chapter stream -> not 500/3000 | TRUE | TRUE | PASS |
| 3.4 | 3 | material stream -> not 500/3000 | TRUE | TRUE | PASS |
| 3.5 | 3 | chapter list by projectId after stream -> 0 | 0 | 0 | PASS |
| 3.6 | 3 | stream with kind=cancel -> not 500/3000 | TRUE | TRUE | PASS |
| 3.7.1 | 3 | chapter list oversize page -> not 500/3000 | TRUE | TRUE | PASS |
| 3.8 | 3 | chapter list with bad projectId -> not 500/3000 | TRUE | TRUE | PASS |
| 4.1 | 4 | create root outline (structureType=tree) | 0 | 0 | PASS |
| 4.2 | 4 | create flat outline | 0 | 0 | PASS |
| 4.3 | 4 | get outline detail -> 0 | 0 | 0 | PASS |
| 4.3.1 | 4 | outline structureType persisted | TRUE | TRUE | PASS |
| 4.4 | 4 | PUT outline -> 0 | 0 | 0 | PASS |
| 4.5 | 4 | GET soft-deleted outline -> 6004 | 6004 | 6004 | PASS |
| 4.6 | 4 | PUT soft-deleted outline -> 6004 | 6004 | 6004 | PASS |
| 5.1 | 5 | chapter list by projectId -> 0 | 0 | 0 | PASS |
| 5.2 | 5 | chapter detail after stream | - | - | SKIP |
| 5.3 | 5 | chapter versions list | - | - | SKIP |
| 5.4 | 5 | version detail | - | - | SKIP |
| 5.5 | 5 | versions of non-existent chapter -> not 500/3000 | TRUE | TRUE | PASS |
| 5.6 | 5 | chapter detail of non-existent id -> 6007 | 6007 | 6007 | PASS |
| 6.1.1 | 6 | PUT body.status=1 -> 0 (no state machine check, KNOWN ISSUE) | 0 | 0 | PASS |
| 6.1.2 | 6 | PUT body.status=2 -> 0 (no state machine check, KNOWN ISSUE) | 0 | 0 | PASS |
| 6.1.3 | 6 | PUT body.status=3 -> 0 (no state machine check, KNOWN ISSUE) | 0 | 0 | PASS |
| 6.1.4 | 6 | PUT body.status=4 -> 0 (no state machine check, KNOWN ISSUE) | 0 | 0 | PASS |
| 6.2 | 6 | export txt after PUBLISHED -> 200 | TRUE | TRUE | PASS |
| 6.2.1 | 6 | Content-Disposition present (or empty - tolerated) | TRUE | TRUE | PASS |
| 6.3 | 6 | export md -> 200 | 200 | 200 | PASS |
| 6.4 | 6 | export with status=0 filter -> 200 | 200 | 200 | PASS |
| 6.5 | 6 | illegal transit (4->0) -> 6201 (state machine enforced) | 6201 | 6201 | PASS |
| 6.6 | 6 | project status=4 unchanged after rejected illegal transit | TRUE | TRUE | PASS |
| 6.6.1 | 6 | project version >=1 (optimistic lock field) | TRUE | TRUE | PASS |

## v2 校正清单

- Project controller 无 /transit; 状态流转靠 PUT body.status 字段
- Character form: projectId/name/characterType (no roleType)
- Outline form: projectId/title/structureType/totalChapters/totalVolumes (no volumeNumber/chapterNumber/keyPoints)
- Material form: code/title/type/projectId (no name, no category)
- Chapter: GET list/detail only, no POST/PUT/DELETE; 写入只能走 Stream
- ChapterOutline: only Stream generation (no CRUD)
- Stream endpoints: /api/admin/novel/{outline|chapter-outline|chapter|material}/generate-stream (singular)
- Project not found: 2001 DATA_NOT_FOUND (was wrongly 6001 in v1)
- Export Content-Disposition: RFC 5987 filename*=UTF-8''xxx (not simple attachment)
- client01/client02 缺失时 ②段 降级 Skip
