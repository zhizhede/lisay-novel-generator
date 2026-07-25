package com.zzdzz.ai.service;

import com.zzdzz.ai.llm.router.ModelType;
import com.zzdzz.ai.persistence.entity.AiModelConfigDO;
import com.zzdzz.ai.persistence.mapper.AiModelConfigMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * {@code ai_model_config} 表 Service 封装。
 *
 * <p>路径说明：按 DEVELOPMENT-STANDARDS §3.2.2，Service 落在 {@code <domain>.service}。
 *
 * <p>职责：Entity 读写；不涉及业务编排。
 * 启动期由 {@code ModelRouter.init()} 调 {@link #listEnabled()} 全量加载到内存。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiModelConfigService {

    private final AiModelConfigMapper mapper;

    /** 启动期全量加载：所有启用且未删除的 Model。 */
    public List<AiModelConfigDO> listEnabled() {
        return mapper.selectAllEnabled();
    }

    /**
     * 取指定类型的全局默认 Model。
     * <p>DB 唯一索引 {@code uk_ai_model_default_per_type} 保证每 {@code type} 至多 1 行 {@code is_default=1}。
     */
    public Optional<AiModelConfigDO> findDefaultByType(ModelType type) {
        if (type == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(mapper.selectDefaultByType(type.name()));
    }
}