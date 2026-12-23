package com.lecturesignplatform.ai.controller;

import com.lecturesignplatform.ai.dto.AskRequest;
import com.lecturesignplatform.ai.service.AiAskService;
import com.lecturesignplatform.ai.vo.AskAnswerVO;
import com.lecturesignplatform.common.context.UserContext;
import com.lecturesignplatform.common.enums.Role;
import com.lecturesignplatform.common.exception.BizException;
import com.lecturesignplatform.common.result.Result;
import com.lecturesignplatform.common.result.ResultCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 智能问数（NL2SQL Agent）入口。
 *
 * <p><b>权限为什么收得紧</b>：这套接口能查全站任意维度的聚合数据，
 * 学生端拿到它等于绕过所有页面直接看全校统计，没有业务理由。
 * 所以和 {@code /query} 域保持一致：仅主办方与管理员。</p>
 *
 * <p><b>为什么只有两个端点</b>：一个是能力自述（前端拿示例问题、看当前引擎是
 * 规则还是大模型），一个是提问。刻意不做"历史会话""收藏问题"这种功能 ——
 * 课程项目的重点是跑通链路，功能堆太多反而说不清每个接口为什么存在。</p>
 */
@Slf4j
@Tag(name = "智能问数", description = "自然语言转 SQL，经安全校验后执行并返回结果与图表")
@RestController
@RequestMapping("/ai")
@RequiredArgsConstructor
public class AiAskController {

    private final AiAskService aiAskService;

    private void requireStaff() {
        Integer role = UserContext.currentRoleCode();
        if (role == null || (role != Role.ADMIN.getCode() && role != Role.ORGANIZER.getCode())) {
            throw new BizException(ResultCode.FORBIDDEN, "仅主办方或管理员可使用智能问数");
        }
    }

    @Operation(summary = "自然语言提问，返回 SQL、结果与结论")
    @PostMapping("/ask")
    public Result<AskAnswerVO> ask(@Validated @RequestBody AskRequest request) {
        requireStaff();
        log.info("智能问数：{}", request.getQuestion());
        return Result.ok(aiAskService.ask(request.getQuestion()));
    }

    @Operation(summary = "能力自述：示例问题、当前引擎、安全上限")
    @GetMapping("/capabilities")
    public Result<Map<String, Object>> capabilities() {
        requireStaff();
        return Result.ok(aiAskService.capabilities());
    }
}
