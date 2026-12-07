package com.lecturesignplatform.registration.job;

import com.lecturesignplatform.registration.service.RegistrationService;
import com.lecturesignplatform.registration.support.LectureQueryPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 未签到自动取消（异常分支的"自动"那一半）。
 * <p>
 * 每 10 分钟扫一次"已开始但尚未收尾"的讲座，把仍是 REGISTERED 的报名单转成 NO_SHOW，
 * 与手工接口 {@code PATCH /api/registrations/{id}/cancel} <b>复用同一个状态机方法</b>，
 * 所以两条入口产出的日志完全一致。
 * <p>
 * 两个前置条件（都要能讲出来）：
 * <ol>
 *   <li>启动类上需要有 {@code @EnableScheduling}（该文件是 zjx 的共享文件，加注解走 PR 说明）；</li>
 *   <li>lecture 域需要实现 {@code LectureQueryPort#findLecturesAwaitingNoShowCheck}；
 *       未实现时默认返回空列表，本任务空转，不会报错。</li>
 * </ol>
 *
 * @author lhg
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RegistrationNoShowJob {

    private static final int BATCH = 50;

    private final RegistrationService registrationService;
    private final ObjectProvider<LectureQueryPort> lectureQueryPortProvider;

    @Scheduled(cron = "0 */10 * * * ?")
    public void scan() {
        LectureQueryPort port = lectureQueryPortProvider.getIfAvailable();
        if (port == null) {
            return;
        }
        List<Long> lectureIds = port.findLecturesAwaitingNoShowCheck(LocalDateTime.now(), BATCH);
        if (lectureIds == null || lectureIds.isEmpty()) {
            return;
        }
        for (Long lectureId : lectureIds) {
            try {
                int changed = registrationService.markNoShowByLecture(lectureId);
                if (changed > 0) {
                    log.info("[未签到取消] 讲座 {} 共处理 {} 条报名单", lectureId, changed);
                }
            } catch (Exception e) {
                // 单场失败不影响其它讲座，下一轮会重试
                log.warn("[未签到取消] 讲座 {} 处理失败：{}", lectureId, e.getMessage());
            }
        }
    }
}