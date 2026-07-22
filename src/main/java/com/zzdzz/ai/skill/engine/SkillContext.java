package com.zzdzz.ai.skill.engine;

import com.zzdzz.ai.skill.model.SkillDefinition;
import com.zzdzz.ai.skill.model.SkillRequest;
import lombok.Getter;

import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Skill 运行时上下文（可变，状态机 Step 间数据载体）。
 *
 * <p><b>分层说明</b>：本对象故意可变，按 Clean Architecture 规范应放在「业务用例层」
 * （即 {@code ai.skill.engine}），与状态机同包，不混入 {@code ai.skill.model} 的纯值对象包。
 * 内层 model 包只放不可变 VO（如 {@link SkillDefinition}、{@link SkillRequest}）。
 *
 * <p><b>线程安全</b>：
 * <ul>
 *   <li>{@link #attributes} 使用 {@link ConcurrentHashMap}，多 Step 写入安全；</li>
 *   <li>{@link #attributesSnapshot()} 返回不可变快照，杜绝外部篡改；</li>
 *   <li>{@link #traceId} 一次构造不可变；</li>
 * </ul>
 *
 * <p><b>严禁跨线程传递</b>（线程池下会泄漏到下一个任务）。
 *
 * @author zzdzz
 * @since 2026-07-22
 */
@Getter
public class SkillContext {

    /** Skill 定义（不可变 VO，跨线程读安全） */
    private final SkillDefinition definition;

    /** Skill 入参（不可变 VO） */
    private final SkillRequest request;

    /** 渲染后的最终 prompt（ContextBuilder 写入） */
    private volatile String renderedPrompt;

    /** 当前调用 traceId（自动生成，用于日志串联） */
    private final String traceId = UUID.randomUUID().toString();

    /** 自由扩展字段（线程安全 Map，供后续 Step 使用） */
    private final Map<String, Object> attributes = new ConcurrentHashMap<>();

    public SkillContext(SkillDefinition definition, SkillRequest request) {
        this.definition = definition;
        this.request = request;
    }

    /** 设置渲染后 prompt（仅 ContextBuilder 调用，volatile 保证可见性） */
    public void setRenderedPrompt(String renderedPrompt) {
        this.renderedPrompt = renderedPrompt;
    }

    /** 设置扩展属性（线程安全） */
    public void setAttribute(String key, Object value) {
        attributes.put(key, value);
    }

    /** 读取单个属性 */
    public Object getAttribute(String key) {
        return attributes.get(key);
    }

    /** 取不可变快照（防止外部篡改内部 Map） */
    public Map<String, Object> attributesSnapshot() {
        return Collections.unmodifiableMap(attributes);
    }

    /** 获取调用方用户 ID（便捷方法） */
    public Long userId() {
        return request.getUserId();
    }

    /** 获取 Skill code（便捷方法） */
    public String skillCode() {
        return definition.getCode();
    }

    /** 获取 traceId 简写（前 8 位） */
    public String shortTraceId() {
        return traceId.substring(0, 8);
    }
}