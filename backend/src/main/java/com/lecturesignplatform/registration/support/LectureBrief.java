package com.lecturesignplatform.registration.support;

import java.time.LocalDateTime;

/**
 * 报名模块需要的"讲座最小信息"。
 * <p>
 * 只保留报名判定真正要用的字段：容量决定能不能占名额，状态与开始时间决定报名是否仍然开放。
 * 不直接依赖 lecture 域的 Entity，避免跨域耦合导致表结构一改就编译不过。
 *
 * @param id        讲座ID
 * @param title     标题
 * @param location  地点
 * @param startTime 开始时间
 * @param endTime   结束时间
 * @param capacity  容量，null 或 <= 0 视为不限名额
 * @param status    讲座状态名（DRAFT/PUBLISHED/CLOSED/ONGOING/FINISHED/ARCHIVED）
 * @param signCode  发布时生成的签到码，未发布为 null；签到域用它核对核销凭证
 * @author lhg
 */
public record LectureBrief(
        Long id,
        String title,
        String location,
        LocalDateTime startTime,
        LocalDateTime endTime,
        Integer capacity,
        String status,
        String signCode) {

    /** 报名是否开放：讲座已发布，且尚未开始 */
    public boolean registrationOpen() {
        boolean published = "PUBLISHED".equals(status);
        boolean notStarted = startTime == null || startTime.isAfter(LocalDateTime.now());
        return published && notStarted;
    }

    /** 是否不限名额 */
    public boolean unlimited() {
        return capacity == null || capacity <= 0;
    }
}