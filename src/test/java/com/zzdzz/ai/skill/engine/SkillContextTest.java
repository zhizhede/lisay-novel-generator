package com.zzdzz.ai.skill.engine;

import com.zzdzz.ai.skill.model.SkillDefinition;
import com.zzdzz.ai.skill.model.SkillRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SkillContext 线程安全 + 不可变快照校验（修复校验报告缺陷 #2）。
 *
 * <p>关键断言：
 * <ul>
 *   <li>并发 setAttribute 不抛 ConcurrentModificationException；</li>
 *   <li>attributesSnapshot 返回不可变视图；</li>
 *   <li>traceId 不可变；</li>
 *   <li>renderedPrompt 写入对其他线程可见（volatile）。</li>
 * </ul>
 */
@DisplayName("SkillContext 线程安全")
class SkillContextTest {

    private SkillContext newCtx() {
        SkillDefinition def = SkillDefinition.builder()
                .code("test.skill")
                .name("test")
                .description("test description")
                .systemPrompt("prompt")
                .status("ACTIVE")
                .build();
        SkillRequest req = SkillRequest.builder()
                .skillCode("test.skill")
                .userInput("hi")
                .vars(Map.of("k", "v"))
                .build();
        return new SkillContext(def, req);
    }

    @Test
    @DisplayName("单线程：setAttribute / getAttribute")
    void shouldSetAndGetAttribute() {
        SkillContext ctx = newCtx();
        ctx.setAttribute("k1", "v1");
        ctx.setAttribute("k2", 42);
        assertThat(ctx.getAttribute("k1")).isEqualTo("v1");
        assertThat(ctx.getAttribute("k2")).isEqualTo(42);
        assertThat(ctx.getAttribute("none")).isNull();
    }

    @Test
    @DisplayName("attributesSnapshot：返回不可变视图")
    void shouldReturnUnmodifiableSnapshot() {
        SkillContext ctx = newCtx();
        ctx.setAttribute("k", "v");
        Map<String, Object> snap = ctx.attributesSnapshot();

        // 不可变：put 抛异常
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> snap.put("x", "y"))
                .isInstanceOf(UnsupportedOperationException.class);

        // 原始 ctx 仍可继续写入
        ctx.setAttribute("k2", "v2");
        assertThat(ctx.attributesSnapshot()).containsKeys("k", "k2");
    }

    @Test
    @DisplayName("traceId：32 位 UUID，每次唯一")
    void shouldGenerateUniqueTraceId() {
        SkillContext c1 = newCtx();
        SkillContext c2 = newCtx();
        assertThat(c1.getTraceId()).isNotEqualTo(c2.getTraceId());
        assertThat(c1.getTraceId()).hasSize(36); // UUID 标准长度
    }

    @Test
    @DisplayName("shortTraceId：前 8 位")
    void shouldHaveShortTraceId() {
        SkillContext ctx = newCtx();
        assertThat(ctx.shortTraceId()).hasSize(8);
        assertThat(ctx.getTraceId()).startsWith(ctx.shortTraceId());
    }

    @Test
    @DisplayName("renderedPrompt：volatile 写入对其他线程可见")
    void shouldBeVolatileAcrossThreads() throws Exception {
        SkillContext ctx = newCtx();
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            pool.submit(() -> {
                try { Thread.sleep(100); } catch (InterruptedException ignored) {}
                ctx.setRenderedPrompt("hello world");
            });
            // 主线程轮询读取（最长等 2s）
            long deadline = System.currentTimeMillis() + 2000;
            while (System.currentTimeMillis() < deadline) {
                if ("hello world".equals(ctx.getRenderedPrompt())) break;
                Thread.sleep(10);
            }
            assertThat(ctx.getRenderedPrompt()).isEqualTo("hello world");
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("并发 100 线程 setAttribute：不能出现 CME 或丢数据")
    void shouldSurviveConcurrentWrites() throws Exception {
        SkillContext ctx = newCtx();
        int threadCount = 100;
        ExecutorService pool = Executors.newFixedThreadPool(16);
        CountDownLatch latch = new CountDownLatch(threadCount);
        AtomicInteger errors = new AtomicInteger();

        for (int i = 0; i < threadCount; i++) {
            final int idx = i;
            pool.submit(() -> {
                try {
                    ctx.setAttribute("key-" + idx, idx);
                } catch (Throwable t) {
                    errors.incrementAndGet();
                } finally {
                    latch.countDown();
                }
            });
        }

        latch.await(5, TimeUnit.SECONDS);
        pool.shutdownNow();

        assertThat(errors.get()).isEqualTo(0);
        Map<String, Object> snap = ctx.attributesSnapshot();
        assertThat(snap).hasSize(threadCount);
        // 抽查 key-0 和 key-99
        assertThat(snap.get("key-0")).isEqualTo(0);
        assertThat(snap.get("key-99")).isEqualTo(99);
    }

    @Test
    @DisplayName("userId / skillCode 便捷方法")
    void shouldExposeConvenienceAccessors() {
        SkillDefinition def = SkillDefinition.builder()
                .code("c").name("n").description("d").systemPrompt("p").status("ACTIVE").build();
        SkillRequest req = SkillRequest.builder()
                .skillCode("c").userInput("hi").userId(42L)
                .vars(new HashMap<>()).build();
        SkillContext ctx = new SkillContext(def, req);
        assertThat(ctx.userId()).isEqualTo(42L);
        assertThat(ctx.skillCode()).isEqualTo("c");
    }
}