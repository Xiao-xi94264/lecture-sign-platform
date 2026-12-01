package com.lecturesignplatform.common.config;

import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import org.apache.ibatis.reflection.MetaObject;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 公共字段自动填充。<b>本文件由 zjx 独占维护。</b>
 *
 * <p>实体上这样标注即可自动写入时间，不用每个 Service 手写 {@code setCreateTime}：</p>
 * <pre>
 * &#64;TableField(value = "create_time", fill = FieldFill.INSERT)
 * private LocalDateTime createTime;
 *
 * &#64;TableField(value = "update_time", fill = FieldFill.INSERT_UPDATE)
 * private LocalDateTime updateTime;
 * </pre>
 *
 * <p>注意：{@code createBy / updateBy} 这里故意不填。操作人 ID 要从登录上下文取，
 * 而登录上下文属于 {@code auth} 域，骨架阶段还没实现。等 zjx 把
 * {@code UserContext}（ThreadLocal 持有当前登录用户）写好之后，在这里补三行即可。
 * 在没有登录上下文时硬编码填 0 或 null，会产生"所有记录操作人都是空"的脏数据。</p>
 */
@Component
public class MetaObjectHandlerImpl implements MetaObjectHandler {

    private static final String CREATE_TIME = "createTime";
    private static final String UPDATE_TIME = "updateTime";

    @Override
    public void insertFill(MetaObject metaObject) {
        LocalDateTime now = LocalDateTime.now();
        this.strictInsertFill(metaObject, CREATE_TIME, LocalDateTime.class, now);
        this.strictInsertFill(metaObject, UPDATE_TIME, LocalDateTime.class, now);
    }

    @Override
    public void updateFill(MetaObject metaObject) {
        this.strictUpdateFill(metaObject, UPDATE_TIME, LocalDateTime.class, LocalDateTime.now());
    }
}
