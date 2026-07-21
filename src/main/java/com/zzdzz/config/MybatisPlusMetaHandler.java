package com.zzdzz.config;

import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import com.zzdzz.common.context.UserContext;
import org.apache.ibatis.reflection.MetaObject;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * MyBatis-Plus 字段自动填充
 */
@Component
public class MybatisPlusMetaHandler implements MetaObjectHandler {

    @Override
    public void insertFill(MetaObject metaObject) {
        LocalDateTime now = LocalDateTime.now();
        strictInsertFill(metaObject, "createdAt", LocalDateTime.class, now);
        strictInsertFill(metaObject, "updatedAt", LocalDateTime.class, now);
        Long uid = UserContext.getUserId();
        if (uid != null) {
            strictInsertFill(metaObject, "createdBy", Long.class, uid);
            strictInsertFill(metaObject, "updatedBy", Long.class, uid);
        }
    }

    @Override
    public void updateFill(MetaObject metaObject) {
        strictUpdateFill(metaObject, "updatedAt", LocalDateTime.class, LocalDateTime.now());
        Long uid = UserContext.getUserId();
        if (uid != null) {
            strictUpdateFill(metaObject, "updatedBy", Long.class, uid);
        }
    }
}