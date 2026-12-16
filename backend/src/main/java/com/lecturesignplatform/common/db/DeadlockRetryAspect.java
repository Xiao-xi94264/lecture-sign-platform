package com.lecturesignplatform.common.db;

import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DeadlockLoserDataAccessException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionSystemException;

import java.util.concurrent.ThreadLocalRandom;

/**
 * 死锁重试切面。
 *
 * <p>顺序很关键：{@code @Order(HIGHEST_PRECEDENCE + 100)} 让本切面跑在
 * {@code @Transactional} 通知<b>外层</b>。否则重试发生在同一个已回滚的事务里，
 * 第二次执行照样报 "Transaction rolled back because it has been marked as rollback-only"。</p>
 *
 * <p>只对明确属于死锁/锁等待的异常重试，随机退避 20~80ms，避免两个事务再次同步撞车。</p>
 */
@Slf4j
@Aspect
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 100)
public class DeadlockRetryAspect {

    @Around("@annotation(retry)")
    public Object around(ProceedingJoinPoint pjp, DeadlockRetry retry) throws Throwable {
        int maxAttempts = Math.max(1, retry.maxAttempts());
        Throwable last = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                return pjp.proceed();
            } catch (Throwable e) {
                if (!isDeadlock(e)) {
                    throw e;
                }
                last = e;
                log.warn("[deadlock] {} 第 {}/{} 次遇到死锁，退避后重试：{}",
                        pjp.getSignature().toShortString(), attempt, maxAttempts, e.getMessage());
                if (attempt == maxAttempts) {
                    break;
                }
                try {
                    Thread.sleep(20L + ThreadLocalRandom.current().nextInt(60));
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
        throw last;
    }

    private boolean isDeadlock(Throwable e) {
        Throwable t = e;
        while (t != null) {
            if (t instanceof DeadlockLoserDataAccessException) {
                return true;
            }
            // 1213 = Deadlock found / 1205 = Lock wait timeout；驱动分别包成这两类
            if (t instanceof CannotAcquireLockException || t instanceof PessimisticLockingFailureException) {
                return true;
            }
            String msg = t.getMessage();
            if (msg != null && (msg.contains("Deadlock found") || msg.contains("Lock wait timeout"))) {
                return true;
            }
            if (t instanceof TransactionSystemException && msg != null && msg.contains("rollback-only")) {
                return false;
            }
            t = t.getCause();
        }
        return false;
    }
}
