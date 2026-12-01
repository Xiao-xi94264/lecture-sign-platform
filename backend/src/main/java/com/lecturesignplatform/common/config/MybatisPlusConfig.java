package com.lecturesignplatform.common.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * MyBatis-Plus 配置。<b>本文件由 zjx 独占维护。</b>
 *
 * <p>注意：本项目锁死 MyBatis-Plus 3.5.7。升到 3.5.9 及以上会踩两个坑：
 * jsqlparser 被拆成独立依赖（分页插件启动即 ClassNotFoundException），
 * 以及部分 InnerInterceptor 包路径调整。要用新版本请全组一起评估，不要个人偷偷升。</p>
 */
@Configuration
public class MybatisPlusConfig {

    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        // 分页插件：必须指定 DbType，否则多数据源场景下方言可能识别错误
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));
        // 乐观锁：实体上标 @Version 的字段自动生效（报名抢名额时配合使用）
        interceptor.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
        return interceptor;
    }
}
