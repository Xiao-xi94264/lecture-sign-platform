package com.lecturesignplatform.lecture.support;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lecturesignplatform.common.enums.LectureStatus;
import com.lecturesignplatform.lecture.entity.Lecture;
import com.lecturesignplatform.lecture.mapper.LectureMapper;
import com.lecturesignplatform.registration.support.LectureBrief;
import com.lecturesignplatform.registration.support.LectureQueryPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * 报名域端口 {@link LectureQueryPort} 在 lecture 域的实现（owner: zjx）。
 *
 * <p><b>依赖方向：</b>{@code lecture → registration.support}。接口由使用方（lhg）声明，
 * 由提供方（本类）实现，所以编译期依赖指向消费者，{@code registration} 反过来<b>不</b>依赖
 * {@code lecture} 的任何类，两个域之间没有循环。这与 {@code UserLookupPort}（lecture 声明、
 * auth 实现）是同一套模式的两端。</p>
 *
 * <p><b>为什么用 Mapper 而不是 {@code LectureService#detail}：</b>Service 的方法带可见性校验
 * （学生看不到别人的草稿，不可见一律按"不存在"抛 {@code 11001}），而端口的两类调用方都
 * 不在正常请求上下文里：定时任务是系统线程、无登录态；报名接口只需判定"能不能报名"，
 * 拿不到讲座就应当返回"讲座不存在"，不该把 Service 的越权异常抛给用户。所以这一层直接读表。</p>
 *
 * <p><b>status 必须转成枚举名再出口：</b>库里存 int code（0~5），而 {@code LectureBrief.status}
 * 是 {@code "PUBLISHED"} 这类字符串。不转的话 {@code "PUBLISHED".equals(1)} 恒为 false，
 * 报名入口会被永久判定为"未开放"，而且不抛异常——静默 bug，最难查。</p>
 */
@Component
@RequiredArgsConstructor
public class LectureQueryAdapter implements LectureQueryPort {

    /**
     * 未签到判定的回看窗口：只处理"结束时间在最近 24 小时内"的讲座。
     *
     * <p>为什么不扫全部已结束讲座：{@code markNoShowByLecture} 是"把该讲座所有 REGISTERED
     * 一次性改成 NO_SHOW"，没有"已判定"标记，扫太久远的数据等于每 10 分钟重复扫一遍历史，
     * 而且会把演示库里刻意保留的历史报名单（例如 2001 那条 REGISTERED）当场改成 NO_SHOW，
     * 演示数据直接失真。24 小时窗口配 10 分钟一次的 cron，足够覆盖正常跑着的服务；
     * 停机超过一天造成的漏判，管理员可用 {@code PATCH /registrations/{id}/cancel} 手工兜底。</p>
     */
    private static final int NO_SHOW_WINDOW_HOURS = 24;

    /** 单次扫描上限，防止一屏全是历史数据时把一轮任务拖成慢查询 */
    private static final int MAX_BATCH = 200;

    private final LectureMapper lectureMapper;

    @Override
    public LectureBrief getBrief(Long lectureId) {
        if (lectureId == null) {
            return null;
        }
        // @TableLogic 会自动补 deleted = 0，已删除的讲座查不到 → 返回 null → 报名侧判"讲座不存在"
        return toBrief(lectureMapper.selectById(lectureId));
    }

    /**
     * 批量取，覆盖默认的逐个查询实现。
     *
     * <p>一页 20 条报名单走默认实现就是 20 次单表查询；这里一条 {@code IN} 查完。
     * 去重与空值过滤在进 SQL 前做掉，避免 {@code IN (null)} 这类边界写法。</p>
     */
    @Override
    public Map<Long, LectureBrief> mapByIds(Collection<Long> lectureIds) {
        if (lectureIds == null || lectureIds.isEmpty()) {
            return Map.of();
        }
        Collection<Long> ids = new LinkedHashSet<>();
        for (Long id : lectureIds) {
            if (id != null) {
                ids.add(id);
            }
        }
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, LectureBrief> result = new LinkedHashMap<>(ids.size());
        for (Lecture lecture : lectureMapper.selectBatchIds(ids)) {
            result.put(lecture.getId(), toBrief(lecture));
        }
        return result;
    }

    /**
     * 找出需要做"未签到判定"的讲座：已过结束时间、且在回看窗口内，排除草稿。
     *
     * <p>判定基准是 <b>end_time</b> 而不是 status。状态是人工点的，操作者可能忘记把讲座
     * 从 ONGOING 点到 FINISHED；而"结束时间到了还没签到"这件事与谁忘了点按钮无关。</p>
     */
    @Override
    public List<Long> findLecturesAwaitingNoShowCheck(LocalDateTime now, int limit) {
        LocalDateTime deadline = now == null ? LocalDateTime.now() : now;
        int size = limit <= 0 ? 50 : Math.min(limit, MAX_BATCH);

        var page = lectureMapper.selectPage(
                new Page<Lecture>(1, size, false),
                Wrappers.<Lecture>lambdaQuery()
                        .select(Lecture::getId)
                        .lt(Lecture::getEndTime, deadline)
                        .ge(Lecture::getEndTime, deadline.minusHours(NO_SHOW_WINDOW_HOURS))
                        .ne(Lecture::getStatus, LectureStatus.DRAFT.getCode())
                        .orderByAsc(Lecture::getEndTime));

        List<Long> ids = new ArrayList<>(page.getRecords().size());
        for (Lecture lecture : page.getRecords()) {
            ids.add(lecture.getId());
        }
        return ids;
    }

    /** 实体 → 报名域最小视图。字段口径见 {@code LectureBrief} 的 record 注释，不要改名。 */
    private LectureBrief toBrief(Lecture lecture) {
        if (lecture == null) {
            return null;
        }
        LectureStatus status = LectureStatus.ofNullable(lecture.getStatus());
        return new LectureBrief(
                lecture.getId(),
                lecture.getTitle(),
                lecture.getLocation(),
                lecture.getStartTime(),
                lecture.getEndTime(),
                lecture.getCapacity(),
                // 脏码时给 null：报名侧 "PUBLISHED".equals(null) = false，保守关掉报名入口
                status == null ? null : status.name(),
                // 签到域核对核销凭证用；未发布为 null，由签到侧决定如何拒绝
                lecture.getSignCode());
    }
}
