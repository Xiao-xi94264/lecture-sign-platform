package com.lecturesignplatform.common.db;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 死锁自动重试标记。
 *
 * <p>InnoDB 遇到死锁会主动挑一个"代价小"的事务回滚（Deadlock found when trying to get lock）。
 * 这不是 bug，而是并发写入的常态：抢座、候补转正这类热点行更新最容易撞上。
 * 正确的处理方式是<b>整个事务重做一次</b>，而不是把错误抛给用户。</p>
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface DeadlockRetry {

    /** 最多尝试次数（含首次） */
    int maxAttempts() default 3;
}
