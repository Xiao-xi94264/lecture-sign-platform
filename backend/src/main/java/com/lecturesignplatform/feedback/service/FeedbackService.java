package com.lecturesignplatform.feedback.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lecturesignplatform.common.context.UserContext;
import com.lecturesignplatform.common.result.PageVO;
import com.lecturesignplatform.feedback.dto.FeedbackQueryDTO;
import com.lecturesignplatform.feedback.entity.Feedback;
import com.lecturesignplatform.feedback.mapper.FeedbackMapper;
import com.lecturesignplatform.feedback.vo.FeedbackVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 讲座评价业务（owner: lqk）。
 *
 * <p>本类只落地<b>只读列表</b>；提交评价（写链路）依赖报名域把报名单推进到
 * {@code ATTENDED} 的公开状态方法，待报名域端口补齐后再接入，本类不直连
 * 报名域 Mapper / 状态机，也不写报名表。</p>
 *
 * <p>评价人昵称：评价表只存 {@code registration_id}，用户昵称需经报名/用户端口回填；
 * 该跨模块只读端口尚未就绪，列表 {@code userName} 暂留空，待端口补齐后回填。
 * 匿名评价（{@code anonymous=1}）无论端口是否就绪，一律不返回评价人。</p>
 *
 * @author lqk
 */
@Service
@RequiredArgsConstructor
public class FeedbackService {

    private final FeedbackMapper feedbackMapper;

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
