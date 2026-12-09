package com.lecturesignplatform.registration.support;

import java.time.LocalDateTime;

/**
 * lecture 域还没接通时的兜底实现（<b>不是</b> Spring Bean，只在 Service 里按需兜底使用）。
 * <p>
 * 目的：让 lhg 的报名/候补/取消全链路在 zjx 的 LectureService 落地之前就能自己跑通、自己截图。
 * 兜底行为：
 * <ul>
 *   <li>任何讲座ID都视为"已发布、尚未开始"，允许报名；</li>
 *   <li>容量固定取自系统属性 {@code lsp.registration.mock-capacity}，默认 3 —— 故意设小，
 *       方便三个账号连点两下就能演示"名额满 → 进候补 → 取消后队首自动转正"。</li>
 * </ul>
 * 接通 lecture 域后这个类自然不再被用到，可删。
 *
 * @author lhg
 */
public class FallbackLectureQueryPort implements LectureQueryPort {

    private static final int MOCK_CAPACITY = Integer.getInteger("lsp.registration.mock-capacity", 3);

    @Override
    public LectureBrief getBrief(Long lectureId) {
        return new LectureBrief(
                lectureId,
                "【mock】讲座 " + lectureId + "（lecture 模块未接通）",
                "待 lecture 域回填",
                LocalDateTime.now().plusDays(3),
                LocalDateTime.now().plusDays(3).plusHours(2),
                MOCK_CAPACITY,
                "PUBLISHED",
                // 兜底场景没有真实讲座，不给码；签到侧对 null 码一律拒绝，避免 mock 链路被误当成可核销
                null);
    }
}