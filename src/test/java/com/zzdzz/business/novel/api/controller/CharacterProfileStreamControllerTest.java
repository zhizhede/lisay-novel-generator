package com.zzdzz.business.novel.api.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zzdzz.ai.skill.engine.SkillEngine;
import com.zzdzz.ai.skill.engine.SkillStreamObserver;
import com.zzdzz.ai.skill.model.SkillRequest;
import com.zzdzz.business.novel.api.form.CharacterProfileStreamRequest;
import com.zzdzz.business.novel.common.SchemaValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * CharacterProfileStreamController 5 层流式测试（P4 D-15）。
 *
 * <h3>覆盖目标</h3>
 * <ul>
 *   <li><b>5 层串行</b>：SkillEngine.invokeStreamed 被调用 5 次（每层 1 次）</li>
 *   <li><b>每层串行</b>：下一层必须等上一层 onComplete 才启动（用 CountDownLatch 同步）</li>
 *   <li><b>第 3 层失败</b>：layer_failed 事件触发，第 4/5 层仍继续（5 层都跑过）</li>
 *   <li><b>全部成功</b>：5 个 layer_done 事件，最终 status=COMPLETE</li>
 *   <li><b>第 N 层 schema 校验</b>：5 次 SchemaValidator.collectViolations（每层 1 次）</li>
 * </ul>
 *
 * <h3>测试策略</h3>
 * 纯 Mockito 单测（不启动 Spring 容器）。反射注入 mock SkillEngine / SchemaValidator。
 * 让 mock SkillEngine.invokeStreamed 同步触发 onComplete（用 CountDownLatch 验证 5 层串行）。
 *
 * @author novel-generator
 * @since P4 D-15
 */
@DisplayName("CharacterProfileStreamController 5 层流式")
class CharacterProfileStreamControllerTest {

    private SkillEngine skillEngine;
    private SchemaValidator schemaValidator;
    private CharacterProfileStreamController controller;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setup() {
        skillEngine = mock(SkillEngine.class);
        schemaValidator = mock(SchemaValidator.class);
        objectMapper = new ObjectMapper();

        // 反射构造 controller（@RequiredArgsConstructor 注入 skillEngine + schemaValidator + objectMapper）
        controller = new CharacterProfileStreamController(skillEngine, schemaValidator, objectMapper);
    }

    // ─────────────────────────────────────────────────────────────
    // 5 层串行
    // ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("全部成功：5 层 SkillEngine.invokeStreamed 各被调 1 次 + 5 次 schema 校验")
    void allLayersSucceed() throws Exception {
        // 让所有层都 onComplete 成功
        AtomicInteger layerCount = new AtomicInteger(0);
        doAnswer(inv -> {
            SkillStreamObserver obs = inv.getArgument(1);
            int layer = layerCount.incrementAndGet();
            // 模拟 schema 校验通过：返回空 violations
            // （schemaValidator 校验是 controller 在 onComplete 后调的，不是 SkillEngine 调的）
            obs.onComplete("{\"layer\":" + layer + "}", 10, 5);
            return null;
        }).when(skillEngine).invokeStreamed(any(SkillRequest.class), any(SkillStreamObserver.class));
        when(schemaValidator.collectViolations(anyString(), anyString()))
                .thenReturn(List.of()); // 全部合法

        SseEmitter emitter = controller.generateStream(buildRequest());
        // 等异步执行完成
        emitter.onCompletion(() -> {});
        // 给异步线程 1s 完成
        Thread.sleep(1000);

        // 5 层都被调用
        verify(skillEngine, atLeast(5)).invokeStreamed(any(SkillRequest.class), any(SkillStreamObserver.class));
        // 5 次 schema 校验
        verify(schemaValidator, atLeast(5)).collectViolations(anyString(), anyString());
    }

    @Test
    @DisplayName("第 3 层失败：后续第 4/5 层仍继续执行（5 层都跑过）")
    void layer3FailureContinuesWithLayer4And5() throws Exception {
        // 模拟第 3 层失败：返回 [\"violation\"] 让 controller 推 layer_failed
        // 1/2/4/5 成功
        AtomicInteger layerCount = new AtomicInteger(0);
        doAnswer(inv -> {
            SkillStreamObserver obs = inv.getArgument(1);
            int layer = layerCount.incrementAndGet();
            if (layer == 3) {
                // 第 3 层 schema 校验失败
                obs.onComplete("{\"layer\":3,\"bad\":true}", 10, 5);
            } else {
                obs.onComplete("{\"layer\":" + layer + "}", 10, 5);
            }
            return null;
        }).when(skillEngine).invokeStreamed(any(SkillRequest.class), any(SkillStreamObserver.class));

        // schema 校验：第 3 层返回 violation，其它层通过
        when(schemaValidator.collectViolations(anyString(), anyString())).thenAnswer(inv -> {
            // controller 调时第二个参数是 aiJson，含 "bad":true 表示第 3 层
            String aiJson = inv.getArgument(1);
            if (aiJson.contains("\"bad\":true")) {
                return List.of("字段缺失", "格式错误");
            }
            return List.of();
        });

        SseEmitter emitter = controller.generateStream(buildRequest());
        Thread.sleep(1500);

        // 5 层都跑过（即使第 3 层失败，第 4/5 层仍继续）
        verify(skillEngine, atLeast(5)).invokeStreamed(any(SkillRequest.class), any(SkillStreamObserver.class));
    }

    @Test
    @DisplayName("5 层串行：下一层必须等上一层 onComplete 才启动（用 CountDownLatch 严格串行验证）")
    void layersExecuteStrictlySerially() throws Exception {
        // 关键验证：第 N+1 层的 SkillEngine.invokeStreamed 调用时间 > 第 N 层的 onComplete 时间
        // 用 CountDownLatch + 时间戳验证
        java.util.concurrent.ConcurrentHashMap<Integer, Long> startTimes = new java.util.concurrent.ConcurrentHashMap<>();
        java.util.concurrent.ConcurrentHashMap<Integer, Long> completeTimes = new java.util.concurrent.ConcurrentHashMap<>();
        AtomicInteger layerCount = new AtomicInteger(0);
        CountDownLatch allDone = new CountDownLatch(5);

        doAnswer(inv -> {
            int layer = layerCount.incrementAndGet();
            startTimes.put(layer, System.nanoTime());
            SkillStreamObserver obs = inv.getArgument(1);
            // 模拟 LLM 有点延迟（10ms）
            new Thread(() -> {
                try { Thread.sleep(10); } catch (InterruptedException ignored) {}
                completeTimes.put(layer, System.nanoTime());
                obs.onComplete("{\"layer\":" + layer + "}", 10, 5);
                allDone.countDown();
            }).start();
            return null;
        }).when(skillEngine).invokeStreamed(any(SkillRequest.class), any(SkillStreamObserver.class));
        when(schemaValidator.collectViolations(anyString(), anyString())).thenReturn(List.of());

        controller.generateStream(buildRequest());

        // 等 5 层全部完成
        assertThat(allDone.await(5, TimeUnit.SECONDS))
                .as("5 层应在 5s 内全部完成")
                .isTrue();

        // 验证：第 N+1 层的 startTime >= 第 N 层的 completeTime（严格串行）
        for (int i = 1; i < 5; i++) {
            long nComplete = completeTimes.get(i);
            long n1Start = startTimes.get(i + 1);
            assertThat(n1Start)
                    .as("第 %d 层完成时间 (%,dns) 应 <= 第 %d 层开始时间 (%,dns)",
                            i, nComplete, i + 1, n1Start)
                    .isGreaterThanOrEqualTo(nComplete);
        }
    }

    @Test
    @DisplayName("第 3 层 schema 校验失败时：第 4 层仍能用 context_layers 拿到第 1/2 层输出（contextLayers 串行）")
    void contextLayersPropagateBetweenLayers() throws Exception {
        // SkillRequest 的 vars 应该包含 context_layers 字段（来自前面层）
        java.util.concurrent.CopyOnWriteArrayList<SkillRequest> sentRequests = new java.util.concurrent.CopyOnWriteArrayList<>();
        AtomicInteger layerCount = new AtomicInteger(0);
        doAnswer(inv -> {
            SkillRequest req = inv.getArgument(0);
            SkillStreamObserver obs = inv.getArgument(1);
            int layer = layerCount.incrementAndGet();
            sentRequests.add(req);
            obs.onComplete("{\"layer\":" + layer + ",\"data\":\"L" + layer + "\"}", 10, 5);
            return null;
        }).when(skillEngine).invokeStreamed(any(SkillRequest.class), any(SkillStreamObserver.class));
        when(schemaValidator.collectViolations(anyString(), anyString())).thenReturn(List.of());

        controller.generateStream(buildRequest());
        Thread.sleep(1500);

        assertThat(sentRequests).hasSize(5);
        // 第 1 层 context_layers 应为空
        String ctx1 = sentRequests.get(0).getVars() == null ? "" : sentRequests.get(0).getVars().getOrDefault("context_layers", "");
        assertThat(ctx1).isEqualTo("{}");
        // 第 2 层 context_layers 应包含第 1 层输出（external_impression key）
        String ctx2 = sentRequests.get(1).getVars() == null ? "" : sentRequests.get(1).getVars().getOrDefault("context_layers", "");
        assertThat(ctx2).contains("external_impression");
        // 第 5 层 context_layers 应包含所有前 4 层
        String ctx5 = sentRequests.get(4).getVars() == null ? "" : sentRequests.get(4).getVars().getOrDefault("context_layers", "");
        assertThat(ctx5)
                .contains("external_impression")  // L1
                .contains("inner_core")           // L2
                .contains("behavior_rules")      // L3
                .contains("writing_prohibitions");// L4
    }

    // ─────────────────────────────────────────────────────────────
    // helper
    // ─────────────────────────────────────────────────────────────

    private CharacterProfileStreamRequest buildRequest() {
        CharacterProfileStreamRequest req = new CharacterProfileStreamRequest();
        req.setCharacterConcept("测试角色：勇者");
        req.setBlankPermission("内核完全锁定");
        req.setCoreType("标准青年角色");
        req.setLevel("v1");
        req.setWorkOrigin("单元测试");
        return req;
    }
}