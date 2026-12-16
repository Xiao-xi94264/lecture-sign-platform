package com.lecturesignplatform.feedback.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lecturesignplatform.feedback.entity.Feedback;
import com.lecturesignplatform.feedback.vo.FeedbackVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 讲座评价 Mapper。单表 CRUD 由 MyBatis-Plus {@link BaseMapper} 提供；
 * 平均分、评分分布等聚合 SQL 放在 stats 域 Mapper 中。
 *
 * <p>唯一需要联表的是「主办方看自己讲座收到的评价」：评价表只存 {@code lecture_id}，
 * 讲座标题和归属人都在 lecture 表里。这里用一条 JOIN 直接把标题带出来，
 * 避免在 Service 里再按 lectureId 逐条回查（一页 10 条就是 10 次往返）。</p>
 */
@Mapper
public interface FeedbackMapper extends BaseMapper<Feedback> {

    /**
     * 按主办方（或全站）分页查询评价，联表带出讲座标题。
     *
     * @param page        分页参数
     * @param organizerId 主办方用户 ID；传 null 表示不限归属（管理员全站视图）
     * @param lectureId   可选，只看某一场讲座
     */
    @Select("""
            <script>
            SELECT f.id, f.registration_id, f.lecture_id, f.score, f.content,
                   f.anonymous, f.create_time, l.title AS lecture_title
            FROM feedback f
            JOIN lecture l ON l.id = f.lecture_id AND l.deleted = 0
            <where>
              <if test="organizerId != null"> AND l.organizer_id = #{organizerId} </if>
              <if test="lectureId != null"> AND f.lecture_id = #{lectureId} </if>
            </where>
            ORDER BY f.create_time DESC
            </script>
            """)
    Page<FeedbackVO> selectPageWithTitle(Page<FeedbackVO> page,
                                         @Param("organizerId") Long organizerId,
                                         @Param("lectureId") Long lectureId);

    /**
     * 学生视角：我提交过的评价。
     *
     * <p>评价表只有 {@code registration_id}，要回到 registration 才知道是谁提交的，
     * 因此这里多 JOIN 一张报名表（走 {@code idx_reg_user_status_lecture} 的 user_id 首列）。</p>
     */
    @Select("""
            <script>
            SELECT f.id, f.registration_id, f.lecture_id, f.score, f.content,
                   f.anonymous, f.create_time, l.title AS lecture_title
            FROM feedback f
            JOIN lecture l ON l.id = f.lecture_id AND l.deleted = 0
            JOIN registration r ON r.id = f.registration_id
            <where>
              AND r.user_id = #{userId}
              <if test="lectureId != null"> AND f.lecture_id = #{lectureId} </if>
            </where>
            ORDER BY f.create_time DESC
            </script>
            """)
    Page<FeedbackVO> selectPageByUser(Page<FeedbackVO> page,
                                      @Param("userId") Long userId,
                                      @Param("lectureId") Long lectureId);
}