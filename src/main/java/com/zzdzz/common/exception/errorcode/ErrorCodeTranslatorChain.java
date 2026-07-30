package com.zzdzz.common.exception.errorcode;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;

/**
 * ErrorCodeTranslator 责任链。
 *
 * <p>启动时按 {@link ErrorCodeTranslator#getOrder()} 升序注入所有实现，
 * 第一个返回非 null 的 translator 胜出。
 *
 * <p>这是修复 🐛 #2（OptimisticLockingFailureException 被兜底为 3000）的核心组件：
 * 让 OptimisticLockTranslator 优先识别并返回 3001 OPTIMISTIC_LOCK。
 */
@Slf4j
@Component
public class ErrorCodeTranslatorChain {

    private final List<ErrorCodeTranslator> translators;

    public ErrorCodeTranslatorChain(List<ErrorCodeTranslator> translators) {
        this.translators = translators.stream()
            .sorted(Comparator.comparingInt(ErrorCodeTranslator::getOrder))
            .toList();
        log.info("[ErrorCodeTranslatorChain] 加载 {} 个 translator: {}",
            translators.size(),
            this.translators.stream()
                .map(t -> t.getClass().getSimpleName() + "(order=" + t.getOrder() + ")")
                .toList()
        );
    }

    /**
     * 沿责任链查找第一个非空映射。
     *
     * @return 业务错误码；如果所有 translator 都不识别，返回 null
     */
    public Integer mapToBizErrorCode(Throwable t) {
        if (t == null) {
            return null;
        }
        for (ErrorCodeTranslator translator : translators) {
            try {
                Integer code = translator.mapToBizErrorCode(t);
                if (code != null) {
                    log.debug("[ErrorCodeTranslator] {} → code={}",
                        translator.getClass().getSimpleName(), code);
                    return code;
                }
            } catch (Exception e) {
                log.warn("[ErrorCodeTranslator] {} 映射异常，跳过",
                    translator.getClass().getSimpleName(), e);
            }
        }
        return null;
    }
}
