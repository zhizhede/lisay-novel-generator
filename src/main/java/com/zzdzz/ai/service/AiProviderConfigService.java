package com.zzdzz.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zzdzz.ai.persistence.entity.AiProviderConfigDO;
import com.zzdzz.ai.persistence.mapper.AiProviderConfigMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * {@code ai_provider_config} 表 Service 封装。
 *
 * <p>路径说明：按 DEVELOPMENT-STANDARDS §3.2.2，Service 落在 {@code <domain>.service}（与 Entity / Mapper 所在的
 * {@code .persistence.entity} / {@code .persistence.mapper} 分离）。
 *
 * <p>职责：Entity 读写；不涉及业务编排（业务编排归 {@code ModelRouter} / 未来 AdminController）。
 * 启动期由 {@code ModelRouter.init()} 调 {@link #listEnabled()} 全量加载到内存。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiProviderConfigService {

    private final AiProviderConfigMapper mapper;

    /** 启动期全量加载：所有启用且未删除的 Provider。 */
    public List<AiProviderConfigDO> listEnabled() {
        return mapper.selectAllEnabled();
    }

    /** 按 {@code provider_code} 查询（忽略软删除）。 */
    public Optional<AiProviderConfigDO> findByCode(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(mapper.selectOne(
                new LambdaQueryWrapper<AiProviderConfigDO>()
                        .eq(AiProviderConfigDO::getProviderCode, code)
                        .eq(AiProviderConfigDO::getDeleted, (short) 0)));
    }
}