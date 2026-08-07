package com.zzdzz.business.novel.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * 小说解析 - 异步执行器配置。
 *
 * <h2>线程池规格</h2>
 * <ul>
 *   <li><b>corePoolSize=2</b>：常驻线程（小说解析不频繁）</li>
 *   <li><b>maxPoolSize=8</b>：最大线程（突发任务缓冲）</li>
 *   <li><b>queueCapacity=50</b>：任务队列（防止瞬时高峰拖垮线程池）</li>
 *   <li><b>rejectedPolicy=CallerRunsPolicy</b>：队列满后让提交线程跑（兜底）</li>
 * </ul>
 *
 * <h2>使用方式</h2>
 * <pre>
 * {@code @Async("novelParseExecutor")}
 * public void runPipeline(long jobId) { ... }
 * </pre>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
@Slf4j
@Configuration
@EnableAsync
public class AsyncConfig {

    /**
     * 小说解析异步执行器。
     */
    @Bean("novelParseExecutor")
    public ThreadPoolTaskExecutor novelParseExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(8);
        executor.setQueueCapacity(50);
        executor.setThreadNamePrefix("novel-parse-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(60);
        executor.initialize();
        log.info("[Async] 小说解析线程池 novelParseExecutor 已注册 (core=2, max=8, queue=50)");
        return executor;
    }
}