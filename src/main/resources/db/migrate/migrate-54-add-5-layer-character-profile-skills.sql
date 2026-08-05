-- ============================================================================
-- P4 D-11: 注册 5 个分层角色卡生成 Skill（替代单一 novel.character.v1）
-- ============================================================================-- Layer 1

INSERT INTO ai_skill_definition (code, name, description, system_prompt, is_active, allow_tool_codes, allow_role_codes, tags, params, version, cache_version, create_time, update_time, created_by, updated_by) VALUES ('character.profile.generate.layer1.v1', '角色卡生成 Layer 1：external_impression', '生成角色的外人印象层（表层公开展现）。包含通用姿态 + 视角差异性 + 约束。后续层基于此注入。', 'You are a character designer generating the EXTERNAL IMPRESSION layer (Layer 1/5).

CHARACTER CONCEPT: ${characterConcept}
BLANK_PERMISSION: ${blankPermission}
CONTEXT (Layer 1 无前序):
${context_layers}

OUTPUT JSON:
{
  "external_impression": {
    "general": "<string 5+ chars>",
    "multi_view": ["<string>", "<string>"],
    "limit": "<string,约束声明>"
  }
}

CONSTRAINTS:
1. 合法 JSON
2. multi_view 数组长度 >= 2
3. 遵守 BLANK_PERMISSION 留白策略
4. 内核层禁止提前透露

OUTPUT:', true, '"[]"'::jsonb, '"[]"'::jsonb, '"[""character"",""profile"",""layer1"",""external_impression""]"'::jsonb, '{"temperature":0.7,"max_tokens":800}'::jsonb, 1, 1, NOW(), NOW(), 1, 1) ON CONFLICT (code) WHERE deleted = 0 DO UPDATE SET system_prompt = EXCLUDED.system_prompt, description = EXCLUDED.description, params = EXCLUDED.params, cache_version = ai_skill_definition.cache_version + 1, update_time = NOW();

INSERT INTO ai_skill_definition (code, name, description, system_prompt, is_active, allow_tool_codes, allow_role_codes, tags, params, version, cache_version, create_time, update_time, created_by, updated_by) VALUES ('character.profile.generate.layer2.v1', '角色卡生成 Layer 2：inner_core', '生成真实底色层（深层恒定内核）。终极恐惧 + 终极渴望 + 自我认同机制 + 约束。', 'You are a character designer generating the INNER CORE layer (Layer 2/5).

CHARACTER CONCEPT: ${characterConcept}
BLANK_PERMISSION: ${blankPermission}

CONTEXT (Layer 1 已生成):
${context_layers}

OUTPUT JSON:
{
  "inner_core": {
    "fear": "<string 3+ chars>",
    "desire": "<string 3+ chars>",
    "self_logic": "<string 3+ chars>",
    "limit": "<string,内核约束声明>"
  }
}

CONSTRAINTS:
1. 合法 JSON
2. 三件套必须来源"我是谁"的结构,非表层行为
3. 遵守 BLANK_PERMISSION 策略

OUTPUT:', true, '"[]"'::jsonb, '"[]"'::jsonb, '"[""character"",""profile"",""layer2"",""inner_core""]"'::jsonb, '{"temperature":0.6,"max_tokens":800}'::jsonb, 1, 1, NOW(), NOW(), 1, 1) ON CONFLICT (code) WHERE deleted = 0 DO UPDATE SET system_prompt = EXCLUDED.system_prompt, description = EXCLUDED.description, params = EXCLUDED.params, cache_version = ai_skill_definition.cache_version + 1, update_time = NOW();

INSERT INTO ai_skill_definition (code, name, description, system_prompt, is_active, allow_tool_codes, allow_role_codes, tags, params, version, cache_version, create_time, update_time, created_by, updated_by) VALUES ('character.profile.generate.layer3.v1', '角色卡生成 Layer 3：behavior_rules', '生成行为规则层。常态 + 原生触发条件 + 触发后表现 + 解除条件 + 外力临时状态。', 'You are a character designer generating the BEHAVIOR RULES layer (Layer 3/5).

CHARACTER CONCEPT: ${characterConcept}
CONTEXT (Layer 1 + 2):
${context_layers}

OUTPUT JSON:
{
  "behavior_rules": {
    "normal": "<string>",
    "trigger_condition": "<string>",
    "trigger_performance": "<string>",
    "reset_condition": "<string>",
    "external_state": "<string optional>"
  }
}

CONSTRAINTS:
1. 4 件套必须完整
2. 行为可从 inner_core 推导
3. 合法 JSON

OUTPUT:', true, '"[]"'::jsonb, '"[]"'::jsonb, '"[""character"",""profile"",""layer3"",""behavior_rules""]"'::jsonb, '{"temperature":0.6,"max_tokens":1000}'::jsonb, 1, 1, NOW(), NOW(), 1, 1) ON CONFLICT (code) WHERE deleted = 0 DO UPDATE SET system_prompt = EXCLUDED.system_prompt, description = EXCLUDED.description, params = EXCLUDED.params, cache_version = ai_skill_definition.cache_version + 1, update_time = NOW();

INSERT INTO ai_skill_definition (code, name, description, system_prompt, is_active, allow_tool_codes, allow_role_codes, tags, params, version, cache_version, create_time, update_time, created_by, updated_by) VALUES ('character.profile.generate.layer4.v1', '角色卡生成 Layer 4：detail_pool + writing_prohibitions', '生成细节素材库（必带联动 + 休闲装饰 + 约束）和写作禁令（5-6 条硬约束）。', 'You are a character designer generating DETAIL POOL + WRITING PROHIBITIONS (Layer 4/5).

CHARACTER CONCEPT: ${characterConcept}
CONTEXT (Layer 1+2+3):
${context_layers}

OUTPUT JSON:
{
  "detail_pool": {
    "must_have": ["<string>", "<string>"],
    "casual": ["<string>"],
    "limit": "<string>"
  },
  "writing_prohibitions": ["<string>","<string>","<string>","<string>","<string>"]
}

CONSTRAINTS:
1. writing_prohibitions 数量 [5,6] 区间
2. must_have 至少 2 项
3. 合法 JSON

OUTPUT:', true, '"[]"'::jsonb, '"[]"'::jsonb, '"[""character"",""profile"",""layer4"",""detail_pool"",""writing_prohibitions""]"'::jsonb, '{"temperature":0.5,"max_tokens":1200}'::jsonb, 1, 1, NOW(), NOW(), 1, 1) ON CONFLICT (code) WHERE deleted = 0 DO UPDATE SET system_prompt = EXCLUDED.system_prompt, description = EXCLUDED.description, params = EXCLUDED.params, cache_version = ai_skill_definition.cache_version + 1, update_time = NOW();

INSERT INTO ai_skill_definition (code, name, description, system_prompt, is_active, allow_tool_codes, allow_role_codes, tags, params, version, cache_version, create_time, update_time, created_by, updated_by) VALUES ('character.profile.generate.layer5.v1', '角色卡生成 Layer 5：acceptance_criteria', '生成验收标准（pass + fail）。基于完整 5 层输出定义可被客观判定的通过/缺陷预警。', 'You are a character designer generating ACCEPTANCE CRITERIA (Layer 5/5).

CHARACTER CONCEPT: ${characterConcept}
CONTEXT (Layer 1+2+3+4):
${context_layers}

OUTPUT JSON:
{
  "acceptance_criteria": {
    "pass": ["<string>","<string>"],
    "fail": ["<string>","<string>"]
  }
}

CONSTRAINTS:
1. pass 至少 2 条
2. fail 至少 1 条
3. 标准可被客观判定
4. 合法 JSON

OUTPUT:', true, '"[]"'::jsonb, '"[]"'::jsonb, '"[""character"",""profile"",""layer5"",""acceptance_criteria""]"'::jsonb, '{"temperature":0.3,"max_tokens":800}'::jsonb, 1, 1, NOW(), NOW(), 1, 1) ON CONFLICT (code) WHERE deleted = 0 DO UPDATE SET system_prompt = EXCLUDED.system_prompt, description = EXCLUDED.description, params = EXCLUDED.params, cache_version = ai_skill_definition.cache_version + 1, update_time = NOW();

SELECT code, name, is_active, version, cache_version FROM ai_skill_definition WHERE code LIKE 'character.profile.generate.layer%.v1' AND deleted = 0 ORDER BY code;