package com.lecturesignplatform.registration.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lecturesignplatform.registration.entity.Registration;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 报名单 Mapper。
 * <p>
 * <b>名额并发控制的核心在这里</b>：{@link #countOccupiedForUpdate(Long)} 用
 * {@code SELECT ... FOR UPDATE} 对 {@code lecture_id} 索引区间加 next-key 锁（行锁 + 间隙锁），
 * 同一讲座的并发报名会被串行化，杜绝"两个请求都数到 9 个、容量 10、结果卖出 11 个名额"的超员。
 * 必须在外层事务内调用，否则锁在语句结束即释放，等于没加。
 *
 * @author lhg
 */
@Mapper
public interface RegistrationMapper extends BaseMapper<Registration> {

    /**
     * 统计某讲座已占用名额的数量，并对该区间加锁（并发报名的串行化点）。
     * <p>
     * 占用名额的状态：REGISTERED / CHECKED_IN / ATTENDED / EVALUATED。
     * WAITLISTED 不占名额；CANCELLED / NO_SHOW / ARCHIVED 已释放。
     */
    @Select("""
            SELECT COUNT(*)
              FROM registration
             WHERE lecture_id = #{lectureId}
               AND deleted = 0
               AND status IN ('REGISTERED', 'CHECKED_IN', 'ATTENDED', 'EVALUATED')
             FOR UPDATE
            """)
    long countOccupiedForUpdate(@Param("lectureId") Long lectureId);

    /** 当前候补队列的最大序号，用于给新候补分配 queue_no（配合上面的 FOR UPDATE 保证不重号） */
    @Select("""
            SELECT IFNULL(MAX(queue_no), 0)
              FROM registration
             WHERE lecture_id = #{lectureId}
               AND deleted = 0
               AND status = 'WAITLISTED'
            """)
    int maxWaitlistQueueNo(@Param("lectureId") Long lectureId);

    /** 取候补队首（queue_no 最小、报名时间最早），并加行锁，避免两个释放动作抢到同一个人 */
    @Select("""
            SELECT *
              FROM registration
             WHERE lecture_id = #{lectureId}
               AND deleted = 0
               AND status = 'WAITLISTED'
             ORDER BY queue_no ASC, applied_at ASC
             LIMIT 1
             FOR UPDATE
            """)
    Registration selectFirstWaitlistForUpdate(@Param("lectureId") Long lectureId);
}