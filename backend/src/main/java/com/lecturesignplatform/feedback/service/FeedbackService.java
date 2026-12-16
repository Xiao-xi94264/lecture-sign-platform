package com.lecturesignplatform.feedback.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lecturesignplatform.checkin.port.RegistrationBrief;
import com.lecturesignplatform.checkin.port.RegistrationReadPort;
import com.lecturesignplatform.checkin.port.RegistrationTransitionPort;
import com.lecturesignplatform.common.context.LoginUser;
import com.lecturesignplatform.common.context.UserContext;
import com.lecturesignplatform.common.exception.BizException;
import com.lecturesignplatform.common.result.PageVO;
import com.lecturesignplatform.common.result.ResultCode;
import com.lecturesignplatform.feedback.dto.FeedbackCreateDTO;
import com.lecturesignplatform.feedback.dto.FeedbackQueryDTO;
import com.lecturesignplatform.feedback.entity.Feedback;
import com.lecturesignplatform.feedback.mapper.FeedbackMapper;
import com.lecturesignplatform.feedback.vo.FeedbackVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * 讲座评价业务（owner: lqk）。
 *
 * <p>只读列表已落地；提交评价按依赖倒置编排：报名摘要与 ATTENDED→EVALUATED 推进经
 * {@link RegistrationReadPort} / {@link RegistrationTransitionPort} 端口调用。
 * 本类不注入报名域 Mapper、不直连报名状态机、不写报名表；端口适配 Bean 由报名域（lhg）提供。</p>
 *
 * <p>端口未接通时 {@code ObjectProvider#getIfAvailable()} 为 null，提交评价抛 40002 业务提示，
 * 不抛 NPE、不返回 500。</p>
 *
 * <p>评价人昵称：评价表只存 {@code registration_id}，用户昵称需经报名/用户端口回填；
 * 该跨模块只读端口尚未就绪，列表 {@code userName} 暂留空。匿名评价（{@code anonymous=1}）
 * 无论端口是否就绪，一律不返回评价人。</p>
 *
 * @author lqk
 */
@Service
@RequiredArgsConstructor
public class FeedbackService {

    private final FeedbackMapper feedbackMapper;
    private final ObjectProvider<RegistrationReadPort> registrationReadPortProvider;
    private final ObjectProvider<RegistrationTransitionPort> registrationTransitionPortProvider;

    /**
     * 评价分页列表，可按讲座过滤，按评价时间倒序。
     */
    public PageVO<FeedbackVO> page(FeedbackQueryDTO query) {
        // 评价区属于登录后内容；未登录由拦截器兜底，这里再取一次身份保证上下文就绪
        UserContext.getRequired();

        LambdaQueryWrapper<Feedback> wrapper = Wrappers.<Feedback>lambdaQuery()
                .eq(query.getLectureId() != null, Feedback::getLectureId, query.getLectureId())
                .orderByDesc(Feedback::getCreateTime);

        Page<Feedback> page = feedbackMapper.selectPage(
                new Page<>(query.safePage(), query.safePageSize()), wrapper);

        List<FeedbackVO> records = new ArrayList<>(page.getRecords().size());
        for (Feedback feedback : page.getRecords()) {
            records.add(toVO(feedback));
        }
        return PageVO.of(records, page.getTotal(), query.safePage(), query.safePageSize());
    }

    /**
     * 「我的评价」三端共用一个接口，按角色决定查谁的数据：
     * <ul>
     *   <li>学生（1）：我提交过的评价；</li>
     *   <li>主办方（2）：我名下讲座收到的评价；</li>
     *   <li>管理员（3）：全站评价。</li>
     * </ul>
     *
     * <p>三端界面同构，差别只在数据口径，所以不拆三个接口，
     * 否则前端要为同一个列表写三套请求逻辑。</p>
     */
    public PageVO<FeedbackVO> pageMine(FeedbackQueryDTO query) {
        LoginUser me = UserContext.getRequired();
        int role = me.roleCode() == null ? 0 : me.roleCode();
        Page<FeedbackVO> page;

        if (role == 1) {
            page = feedbackMapper.selectPageByUser(
                    new Page<>(query.safePage(), query.safePageSize()), me.id(), query.getLectureId());
        } else {
            // 管理员看全站（null 不过滤），主办方收口到自己名下
            Long organizerId = role == 3 ? null : me.id();
            page = feedbackMapper.selectPageWithTitle(
                    new Page<>(query.safePage(), query.safePageSize()), organizerId, query.getLectureId());
        }

        for (FeedbackVO vo : page.getRecords()) {
            // 匿名评价一律不暴露评价人；非匿名的昵称端口仍未就绪，保持 null
            vo.setUserName(null);
        }
        return PageVO.of(page.getRecords(), page.getTotal(), query.safePage(), query.safePageSize());
    }

    /**
     * 提交评价：定位报名单 → 校验归属/已听讲/重复评价 → 写评价记录 → 推进 ATTENDED→EVALUATED。
     */
    @Transactional(rollbackFor = Exception.class)
    public void submit(FeedbackCreateDTO dto) {
        LoginUser me = UserContext.getRequired();
        RegistrationReadPort readPort = requireReadPort();
        RegistrationTransitionPort transitionPort = requireTransitionPort();

        if (dto.getScore() == null || dto.getScore() < 1 || dto.getScore() > 5) {
            throw new BizException(ResultCode.FEEDBACK_SCORE_ILLEGAL);
        }

        RegistrationBrief brief = readPort.findById(dto.getRegistrationId());
        if (brief == null) {
            throw new BizException(ResultCode.REGISTRATION_NOT_FOUND);
        }
        if (!me.id().equals(brief.userId())) {
            throw new BizException(ResultCode.FORBIDDEN);
        }
        // 重复判断必须在状态判断之前：已评价的报名单状态是 EVALUATED，
        // 若先判 attended() 会落到「听完讲座后才能评价」，与事实不符，属错误信息不准确。
        if (countByRegistration(brief.id()) > 0) {
            throw new BizException(ResultCode.FEEDBACK_DUPLICATE);
        }
        if (!brief.attended()) {
            throw new BizException(ResultCode.FEEDBACK_NOT_ALLOWED);
        }

        Feedback feedback = new Feedback();
        feedback.setRegistrationId(brief.id());
        feedback.setLectureId(brief.lectureId());
        feedback.setScore(dto.getScore());
        feedback.setContent(dto.getContent());
        feedback.setAnonymous(normalizeAnonymous(dto.getAnonymous()));
        feedbackMapper.insert(feedback);

        transitionPort.markEvaluated(brief.id(), me.id(), "USER", null);
    }

    // ==================== 内部辅助 ====================

    private long countByRegistration(Long registrationId) {
        Long count = feedbackMapper.selectCount(
                Wrappers.<Feedback>lambdaQuery()
                        .eq(Feedback::getRegistrationId, registrationId));
        return count == null ? 0L : count;
    }

    private int normalizeAnonymous(Integer anonymous) {
        return anonymous != null && anonymous == 1 ? 1 : 0;
    }

    private RegistrationReadPort requireReadPort() {
        RegistrationReadPort port = registrationReadPortProvider.getIfAvailable();
        if (port == null) {
            throw new BizException(ResultCode.SYSTEM_ERROR, "报名域只读端口未就绪，评价功能暂不可用");
        }
        return port;
    }

    private RegistrationTransitionPort requireTransitionPort() {
        RegistrationTransitionPort port = registrationTransitionPortProvider.getIfAvailable();
        if (port == null) {
            throw new BizException(ResultCode.SYSTEM_ERROR, "报名域状态推进端口未就绪，评价功能暂不可用");
        }
        return port;
    }

    private FeedbackVO toVO(Feedback feedback) {
        FeedbackVO vo = new FeedbackVO();
        vo.setId(feedback.getId());
        vo.setRegistrationId(feedback.getRegistrationId());
        vo.setLectureId(feedback.getLectureId());
        vo.setScore(feedback.getScore());
        vo.setContent(feedback.getContent());
        vo.setAnonymous(feedback.getAnonymous());
        vo.setCreateTime(feedback.getCreateTime());
        // 匿名一律不返回评价人；非匿名的昵称待报名/用户只读端口补齐后回填，当前先置空
        vo.setUserName(null);
        return vo;
    }
}
