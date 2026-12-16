package com.lecturesignplatform.venue.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.lecturesignplatform.common.context.UserContext;
import com.lecturesignplatform.common.enums.RegistrationStatus;
import com.lecturesignplatform.common.exception.BizException;
import com.lecturesignplatform.common.result.ResultCode;
import com.lecturesignplatform.lecture.entity.Lecture;
import com.lecturesignplatform.lecture.mapper.LectureMapper;
import com.lecturesignplatform.registration.entity.Registration;
import com.lecturesignplatform.registration.mapper.RegistrationMapper;
import com.lecturesignplatform.venue.entity.Venue;
import com.lecturesignplatform.venue.entity.VenueSeat;
import com.lecturesignplatform.venue.mapper.VenueSeatMapper;
import com.lecturesignplatform.venue.vo.SeatMapVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 座位分配：学生自选座位 / 系统随机分配 / 释放座位。
 *
 * <p><b>三道防线（和报名抢名额是同一套思路）</b></p>
 * <ol>
 *   <li>先查这座位有没有被别人占，占了解析出人话错误；</li>
 *   <li>再用唯一键 {@code uk_lecture_seat(lecture_id, seat_no)} 兜底：
 *       两个请求同时选 A1，后到者直接 {@link DuplicateKeyException}，
 *       转换成"手慢了"而不是 500；</li>
 *   <li>{@code @Transactional} 保证"清旧座位 + 写新座位"是一个原子动作，
 *       换座不会出现新旧两个座位同时占着。</li>
 * </ol>
 *
 * <p><b>为什么只有已报名的人能选座：</b>候补（WAITLISTED）还没占到名额，
 * 让他先挑座位会出现"候补却锁着座位"的漏洞，所以状态白名单里没有它。</p>
 *
 * @author lhg
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SeatService {

    /** 只有占住名额的报名单才能选座 */
    private static final Set<RegistrationStatus> SEAT_ALLOWED = Set.of(
            RegistrationStatus.REGISTERED,
            RegistrationStatus.CHECKED_IN,
            RegistrationStatus.ATTENDED,
            RegistrationStatus.EVALUATED);

    private final LectureMapper lectureMapper;
    private final RegistrationMapper registrationMapper;
    private final VenueSeatMapper venueSeatMapper;
    private final VenueService venueService;

    /** 本场座位图（带"我的座位"标记） */
    public SeatMapVO seatMapOfLecture(Long lectureId) {
        Lecture lecture = requireLecture(lectureId);
        Venue venue = requireVenueOf(lecture);
        return venueService.buildSeatMap(venue, lectureId, UserContext.currentUserId());
    }

    /** 自选座位 */
    @Transactional(rollbackFor = Exception.class)
    public SeatMapVO claim(Long lectureId, String seatNo) {
        requireStudent();
        Long userId = UserContext.currentUserId();
        Lecture lecture = requireLecture(lectureId);
        Venue venue = requireVenueOf(lecture);
        Registration registration = requireSeatAllowedRegistration(lectureId, userId);

        String normalized = seatNo.trim().toUpperCase();
        VenueSeat seat = venueSeatMapper.selectOne(Wrappers.<VenueSeat>lambdaQuery()
                .eq(VenueSeat::getVenueId, venue.getId())
                .eq(VenueSeat::getSeatNo, normalized));
        if (seat == null) {
            throw new BizException(ResultCode.PARAM_ERROR, "座位 " + normalized + " 不在本场地的座位图中");
        }
        if (seat.getStatus() != null && seat.getStatus() == 0) {
            throw new BizException(ResultCode.PARAM_ERROR, "座位 " + normalized + " 已停用");
        }

        Registration holder = registrationMapper.selectOne(Wrappers.<Registration>lambdaQuery()
                .eq(Registration::getLectureId, lectureId)
                .eq(Registration::getSeatNo, normalized));
        if (holder != null && !holder.getId().equals(registration.getId())) {
            throw new BizException(ResultCode.PARAM_ERROR, "座位 " + normalized + " 已被他人选走，换一个吧");
        }

        assign(registration, normalized, "SELF");
        log.info("用户 {} 在讲座 {} 自选座位 {}", userId, lectureId, normalized);
        return venueService.buildSeatMap(venue, lectureId, userId);
    }

    /** 随机分配一个空位（懒人模式） */
    @Transactional(rollbackFor = Exception.class)
    public SeatMapVO assignRandom(Long lectureId) {
        requireStudent();
        Long userId = UserContext.currentUserId();
        Lecture lecture = requireLecture(lectureId);
        Venue venue = requireVenueOf(lecture);
        Registration registration = requireSeatAllowedRegistration(lectureId, userId);

        List<VenueSeat> all = venueService.ensureSeats(venue);
        List<String> occupied = registrationMapper.selectList(Wrappers.<Registration>lambdaQuery()
                        .eq(Registration::getLectureId, lectureId)
                        .isNotNull(Registration::getSeatNo))
                .stream().map(Registration::getSeatNo).toList();

        List<VenueSeat> candidates = new ArrayList<>();
        for (VenueSeat seat : all) {
            boolean enabled = seat.getStatus() == null || seat.getStatus() == 1;
            if (enabled && !occupied.contains(seat.getSeatNo())) {
                candidates.add(seat);
            }
        }
        if (candidates.isEmpty()) {
            throw new BizException(ResultCode.PARAM_ERROR, "该场地已没有空位了，请联系主办方");
        }

        VenueSeat picked = candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
        assign(registration, picked.getSeatNo(), "RANDOM");
        log.info("用户 {} 在讲座 {} 随机分配到座位 {}", userId, lectureId, picked.getSeatNo());
        return venueService.buildSeatMap(venue, lectureId, userId);
    }

    /** 释放座位（学生自己取消占座，报名状态不变） */
    @Transactional(rollbackFor = Exception.class)
    public SeatMapVO release(Long lectureId) {
        requireStudent();
        Long userId = UserContext.currentUserId();
        Lecture lecture = requireLecture(lectureId);
        Venue venue = requireVenueOf(lecture);
        Registration registration = requireSeatAllowedRegistration(lectureId, userId);
        assign(registration, null, null);
        return venueService.buildSeatMap(venue, lectureId, userId);
    }

    // ==================================================================
    // 内部工具
    // ==================================================================

    /**
     * 管理员只负责管理，不参与选座。
     *
     * <p>前端已经不给管理员"选座位"菜单，这里再做一次校验：管理员没有报名单，
     * 真让他点进来也会在 {@code requireSeatAllowedRegistration} 里报"你还没有报名"，
     * 提示词会让人以为是系统 bug。直接拦在入口，说清"管理员只看座位图"。</p>
     */
    private void requireStudent() {
        if (UserContext.isAdmin()) {
            throw new BizException(ResultCode.FORBIDDEN, "管理员账号只查看座位图，不参与选座");
        }
    }

    /**
     * 写座位号。唯一键冲突时转换成业务异常——
     * 这说明有另一个人在你提交的一瞬间选走了同一座位。
     */
    private void assign(Registration registration, String seatNo, String assignType) {
        try {
            registrationMapper.update(null, Wrappers.<Registration>lambdaUpdate()
                    .eq(Registration::getId, registration.getId())
                    .set(Registration::getSeatNo, seatNo)
                    .set(Registration::getSeatAssignType, assignType));
            registration.setSeatNo(seatNo);
            registration.setSeatAssignType(assignType);
        } catch (DuplicateKeyException e) {
            throw new BizException(ResultCode.PARAM_ERROR, "手慢了，座位 " + seatNo + " 刚被其他同学选走");
        }
    }

    private Lecture requireLecture(Long lectureId) {
        Lecture lecture = lectureMapper.selectById(lectureId);
        if (lecture == null) {
            throw new BizException(ResultCode.LECTURE_NOT_FOUND);
        }
        return lecture;
    }

    private Venue requireVenueOf(Lecture lecture) {
        if (lecture.getVenueId() == null) {
            throw new BizException(ResultCode.PARAM_ERROR, "主办方尚未为这场讲座安排场地，暂不能选座");
        }
        return venueService.requireVenue(lecture.getVenueId());
    }

    private Registration requireSeatAllowedRegistration(Long lectureId, Long userId) {
        Registration registration = registrationMapper.selectOne(Wrappers.<Registration>lambdaQuery()
                .eq(Registration::getLectureId, lectureId)
                .eq(Registration::getUserId, userId));
        if (registration == null) {
            throw new BizException(ResultCode.REGISTRATION_NOT_FOUND, "你还没有报名这场讲座");
        }
        if (!SEAT_ALLOWED.contains(registration.getStatus())) {
            throw new BizException(ResultCode.REGISTRATION_ILLEGAL_TRANSITION,
                    "当前报名状态（" + registration.getStatus().getDesc() + "）不能选座，请先完成报名");
        }
        return registration;
    }
}
