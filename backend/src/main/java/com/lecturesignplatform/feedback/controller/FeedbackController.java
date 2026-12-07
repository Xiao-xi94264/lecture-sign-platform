package com.lecturesignplatform.feedback.controller;

import com.lecturesignplatform.common.result.PageVO;
import com.lecturesignplatform.common.result.Result;
import com.lecturesignplatform.feedback.dto.FeedbackQueryDTO;
import com.lecturesignplatform.feedback.service.FeedbackService;
import com.lecturesignplatform.feedback.vo.FeedbackVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 讲座评价接口（owner: lqk）。
 *
 * <p>路径相对 context-path（已是 {@code /api}），不写 {@code /api} 前缀。
 * 提交评价接口待报名域状态推进端口补齐后接入。</p>
 *
 * @author lqk
 */
@Tag(name = "讲座评价", description = "评价列表（匿名不展示评价人）")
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
}
