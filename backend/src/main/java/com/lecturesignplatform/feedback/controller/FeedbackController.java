package com.lecturesignplatform.feedback.controller;

import com.lecturesignplatform.common.result.PageVO;
import com.lecturesignplatform.common.result.Result;
import com.lecturesignplatform.feedback.dto.FeedbackCreateDTO;
import com.lecturesignplatform.feedback.dto.FeedbackQueryDTO;
import com.lecturesignplatform.feedback.service.FeedbackService;
import com.lecturesignplatform.feedback.vo.FeedbackVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 讲座评价接口（owner: lqk）。
 *
 * <p>路径相对 context-path（已是 {@code /api}），不写 {@code /api} 前缀。
 * 提交评价经报名域只读/推进端口编排，端口适配 Bean 由报名域（lhg）提供，未接通时返回业务提示。</p>
 *
 * @author lqk
 */
@Tag(name = "讲座评价", description = "评价提交与列表（匿名不展示评价人）")
@RestController
@RequiredArgsConstructor
@RequestMapping("/feedbacks")
public class FeedbackController {

    private final FeedbackService feedbackService;

    @Operation(summary = "评价分页列表", description = "可按讲座 ID 过滤，按评价时间倒序；匿名评价不返回评价人")
    @GetMapping
    public Result<PageVO<FeedbackVO>> page(FeedbackQueryDTO query) {
        return Result.ok(feedbackService.page(query));
    }

    @Operation(summary = "我名下讲座的评价", description = "主办方只看自己名下讲座收到的评价，管理员看全站；可按讲座 ID 过滤")
    @GetMapping("/mine")
    public Result<PageVO<FeedbackVO>> mine(FeedbackQueryDTO query) {
        return Result.ok(feedbackService.pageMine(query));
    }

    @Operation(summary = "提交评价", description = "校验本人归属、已听讲状态与重复评价后写评价记录并推进报名状态；评分 1~5，内容不超过 500 字")
    @PostMapping
    public Result<Void> submit(@Valid @RequestBody FeedbackCreateDTO dto) {
        feedbackService.submit(dto);
        return Result.ok();
    }
}
