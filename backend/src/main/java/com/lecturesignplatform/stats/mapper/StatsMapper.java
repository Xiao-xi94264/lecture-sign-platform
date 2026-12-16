package com.lecturesignplatform.stats.mapper;

import com.lecturesignplatform.stats.vo.LectureStatsVO;
import com.lecturesignplatform.stats.vo.StatsOverviewVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

/**
 * 统计聚合 Mapper（owner: lqk）。
 *
 * <p>只做只读聚合，读取 registration / checkin_record / feedback / lecture 四张表，
 * 不写别人的表，也不注入别的域的 Mapper。讲座标题由 Service 层经讲座域端口回填；
 * 讲座总数在本 Mapper 内只读 COUNT，不做关联 JOIN。</p>
 *
 * <p>口径约定（与 VO 注释一致）：</p>
 * <ul>
 *   <li>到场率 = 签到人数 / 有效报名人数；有效报名剔除候补、已取消、未签到取消；</li>
 *   <li>分母为 0 时到场率与均分由 Service 兜底为 0，不返回 null；</li>
 *   <li>评分均分保留一位小数，签到/报名计数为整数。</li>
 * </ul>
 *
 * <p><b>状态口径</b>：报名单有效状态集合 {@code validStatuses} 由 Service 传入
 * （REGISTERED / CHECKED_IN / ATTENDED / EVALUATED / NO_SHOW）。{@code NO_SHOW} 必须计入分母：
 * 到场率考核的正是"报了名但没来"的情况，把它剔除会让到场率恒等于 100%。
 * 候补、已取消、已归档不计入。</p>
 */
@Mapper
public interface StatsMapper {

    /**
     * 总览聚合：有效报名数、签到数、评价数、全站平均评分。
     * 讲座总数由 {@link #countLectures()} 只读 lecture 表回填；到场率由 Service 按兜底口径计算。
     *
     * @param startDate      起始日期（含），可空
     * @param endDate        截止日期（含），可空
     * @param validStatuses  有效报名状态集合，可空（空则不按状态过滤）
     */
    @Select("""
            <script>
            SELECT
              (SELECT COUNT(*) FROM lecture l
                WHERE l.deleted = 0
                <if test="organizerId != null"> AND l.organizer_id = #{organizerId}</if>
              ) AS totalLectures,
              (SELECT COUNT(*) FROM registration
                WHERE deleted = 0
                <!-- 只算已经开过的讲座：未来讲座的报名还没到签到时间，
                     计入分母会让"到场率"变成"报名未开始"的假象 -->
                AND lecture_id IN (SELECT l3.id FROM lecture l3
                                    WHERE l3.deleted = 0 AND l3.start_time &lt;= NOW())
                <if test="organizerId != null">
                  AND lecture_id IN (SELECT l.id FROM lecture l
                                      WHERE l.organizer_id = #{organizerId} AND l.deleted = 0)
                </if>
                <if test="validStatuses != null and !validStatuses.isEmpty()">
                  AND status IN
                  <foreach collection="validStatuses" item="s" open="(" separator="," close=")">#{s}</foreach>
                </if>
                <if test="startDate != null"> AND DATE(applied_at) &gt;= #{startDate}</if>
                <if test="endDate != null"> AND DATE(applied_at) &lt;= #{endDate}</if>
              ) AS totalRegistrations,
              (SELECT COUNT(*) FROM checkin_record c
                JOIN registration r ON r.id = c.registration_id AND r.deleted = 0
                WHERE c.deleted = 0
                AND c.lecture_id IN (SELECT l4.id FROM lecture l4
                                      WHERE l4.deleted = 0 AND l4.start_time &lt;= NOW())
                <if test="organizerId != null">
                  AND c.lecture_id IN (SELECT l.id FROM lecture l
                                        WHERE l.organizer_id = #{organizerId} AND l.deleted = 0)
                </if>
                <if test="validStatuses != null and !validStatuses.isEmpty()">
                  AND r.status IN
                  <foreach collection="validStatuses" item="s" open="(" separator="," close=")">#{s}</foreach>
                </if>
                <if test="startDate != null"> AND DATE(c.checkin_time) &gt;= #{startDate}</if>
                <if test="endDate != null"> AND DATE(c.checkin_time) &lt;= #{endDate}</if>
              ) AS totalCheckins,
              (SELECT COUNT(*) FROM feedback
                WHERE deleted = 0
                <if test="organizerId != null">
                  AND lecture_id IN (SELECT l.id FROM lecture l
                                      WHERE l.organizer_id = #{organizerId} AND l.deleted = 0)
                </if>
                <if test="startDate != null"> AND DATE(create_time) &gt;= #{startDate}</if>
                <if test="endDate != null"> AND DATE(create_time) &lt;= #{endDate}</if>
              ) AS totalFeedbacks,
              (SELECT ROUND(AVG(score), 1) FROM feedback
                WHERE deleted = 0
                <if test="organizerId != null">
                  AND lecture_id IN (SELECT l.id FROM lecture l
                                      WHERE l.organizer_id = #{organizerId} AND l.deleted = 0)
                </if>
                <if test="startDate != null"> AND DATE(create_time) &gt;= #{startDate}</if>
                <if test="endDate != null"> AND DATE(create_time) &lt;= #{endDate}</if>
              ) AS avgScore
            </script>
            """)
    StatsOverviewVO selectOverview(@Param("startDate") LocalDate startDate,
                                   @Param("endDate") LocalDate endDate,
                                   @Param("validStatuses") Collection<String> validStatuses,
                                   @Param("organizerId") Long organizerId);

    /**
     * 按讲座统计有效报名人数，返回行仅填充 lectureId 与 registrationCount。
     */
    @Select("""
            <script>
            SELECT lecture_id AS lectureId, COUNT(*) AS registrationCount
              FROM registration
             WHERE deleted = 0
              <if test="lectureId != null"> AND lecture_id = #{lectureId}</if>
              <if test="organizerId != null">
                AND lecture_id IN (SELECT l.id FROM lecture l
                                    WHERE l.organizer_id = #{organizerId} AND l.deleted = 0)
              </if>
              <if test="validStatuses != null and !validStatuses.isEmpty()">
                AND status IN
                <foreach collection="validStatuses" item="s" open="(" separator="," close=")">#{s}</foreach>
              </if>
              <if test="startDate != null"> AND DATE(applied_at) &gt;= #{startDate}</if>
              <if test="endDate != null"> AND DATE(applied_at) &lt;= #{endDate}</if>
              <!-- 到场率只统计"已经开过"的讲座：未来讲座的报名单还没机会签到，
                   计进分母会把到场率压低成"报名但没来"的假象 -->
              <if test="onlyStarted">
                AND lecture_id IN (SELECT l2.id FROM lecture l2 WHERE l2.deleted = 0 AND l2.start_time &lt;= NOW())
              </if>
             GROUP BY lecture_id
             <if test="limit != null and limit > 0"> ORDER BY COUNT(*) DESC LIMIT #{limit}</if>
            </script>
            """)
    List<LectureStatsVO> countRegistrationsByLecture(@Param("lectureId") Long lectureId,
                                                      @Param("startDate") LocalDate startDate,
                                                      @Param("endDate") LocalDate endDate,
                                                      @Param("validStatuses") Collection<String> validStatuses,
                                                      @Param("limit") Integer limit,
                                                      @Param("organizerId") Long organizerId,
                                                      @Param("onlyStarted") boolean onlyStarted);

    /**
     * 按讲座统计签到人数，返回行仅填充 lectureId 与 checkinCount。
     *
     * <p><b>必须 JOIN registration 并按有效报名状态过滤</b>：签到记录的归属是报名单，
     * 若只数 {@code checkin_record}，已归档（ARCHIVED）报名单的签到会进入分子却不在分母，
     * 到场率就会算出 116.67% 这种不可能的值。分子恒为分母的子集，结果才天然 ≤ 100%。</p>
     */
    @Select("""
            <script>
            SELECT c.lecture_id AS lectureId, COUNT(*) AS checkinCount
              FROM checkin_record c
              JOIN registration r ON r.id = c.registration_id AND r.deleted = 0
             WHERE c.deleted = 0
              <if test="lectureId != null"> AND c.lecture_id = #{lectureId}</if>
              <if test="organizerId != null">
                AND c.lecture_id IN (SELECT l.id FROM lecture l
                                      WHERE l.organizer_id = #{organizerId} AND l.deleted = 0)
              </if>
              <if test="lectureIds != null and !lectureIds.isEmpty()">
                AND c.lecture_id IN
                <foreach collection="lectureIds" item="lid" open="(" separator="," close=")">#{lid}</foreach>
              </if>
              <if test="validStatuses != null and !validStatuses.isEmpty()">
                AND r.status IN
                <foreach collection="validStatuses" item="s" open="(" separator="," close=")">#{s}</foreach>
              </if>
              <if test="startDate != null"> AND DATE(c.checkin_time) &gt;= #{startDate}</if>
              <if test="endDate != null"> AND DATE(c.checkin_time) &lt;= #{endDate}</if>
             GROUP BY c.lecture_id
            </script>
            """)
    List<LectureStatsVO> countCheckinsByLecture(@Param("lectureId") Long lectureId,
                                                @Param("startDate") LocalDate startDate,
                                                @Param("endDate") LocalDate endDate,
                                                @Param("validStatuses") Collection<String> validStatuses,
                                                @Param("lectureIds") Collection<Long> lectureIds,
                                                @Param("organizerId") Long organizerId);

    /**
     * 主办方名下「最近 N 场」讲座的有效报名数。
     *
     * <p>为什么不复用 {@link #countRegistrationsByLecture} 的「按报名数倒序」：
     * 一个主办方名下几百场讲座，报名量差异不大，按报名数取前 N 场等于随机挑了几场，
     * 而主办方真正想看的是"我最近办的这几场，到底来了多少人"。所以按讲座开始时间倒序截断。</p>
     */
    @Select("""
            <script>
            SELECT r.lecture_id AS lectureId, COUNT(*) AS registrationCount
              FROM registration r
              JOIN lecture l ON l.id = r.lecture_id AND l.deleted = 0
             WHERE r.deleted = 0 AND l.organizer_id = #{organizerId}
              <!-- 只看已经开过的讲座：未来讲座报名单还没到签到时间 -->
              AND l.start_time &lt;= NOW()
              <if test="startDate != null"> AND DATE(l.start_time) &gt;= #{startDate}</if>
              <if test="endDate != null"> AND DATE(l.start_time) &lt;= #{endDate}</if>
              <if test="validStatuses != null and !validStatuses.isEmpty()">
                AND r.status IN
                <foreach collection="validStatuses" item="s" open="(" separator="," close=")">#{s}</foreach>
              </if>
             GROUP BY r.lecture_id
             ORDER BY MAX(l.start_time) DESC
             LIMIT #{limit}
            </script>
            """)
    List<LectureStatsVO> countOwnRecentRegistrations(@Param("organizerId") Long organizerId,
                                                     @Param("startDate") LocalDate startDate,
                                                     @Param("endDate") LocalDate endDate,
                                                     @Param("validStatuses") Collection<String> validStatuses,
                                                     @Param("limit") int limit);

    /**
     * 全站讲座总数（只读 lecture 表，不写）。
     * 与报名/签到/评价聚合分开查询，避免子查询嵌套过多。
     */
    @Select("SELECT COUNT(*) FROM lecture WHERE deleted = 0")
    Long countLectures();

    /**
     * 按讲座统计评价条数与平均评分，返回行填充 lectureId、feedbackCount、avgScore。
     */
    @Select("""
            <script>
            SELECT lecture_id AS lectureId,
                   COUNT(*) AS feedbackCount,
                   ROUND(AVG(score), 1) AS avgScore
              FROM feedback
             WHERE deleted = 0
              <if test="lectureId != null"> AND lecture_id = #{lectureId}</if>
              <if test="startDate != null"> AND DATE(create_time) &gt;= #{startDate}</if>
              <if test="endDate != null"> AND DATE(create_time) &lt;= #{endDate}</if>
             GROUP BY lecture_id
            </script>
            """)
    List<LectureStatsVO> countFeedbacksByLecture(@Param("lectureId") Long lectureId,
                                                  @Param("startDate") LocalDate startDate,
                                                  @Param("endDate") LocalDate endDate);
}
