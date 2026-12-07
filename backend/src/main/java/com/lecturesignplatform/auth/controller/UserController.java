package com.lecturesignplatform.auth.controller;

import com.lecturesignplatform.auth.dto.UserQuery;
import com.lecturesignplatform.auth.dto.UserStatusDTO;
import com.lecturesignplatform.auth.service.UserService;
import com.lecturesignplatform.auth.vo.UserVO;
import com.lecturesignplatform.common.result.PageVO;
import com.lecturesignplatform.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户管理接口（owner: zjx），仅管理员可用。
 *
 * <p><b>本项目不做用户管理前端页面</b>，这两个接口的用途是在 Knife4j / Apifox 里
 * 演示"权限分层"与"分页查询"，答辩时按接口文档走一遍即可。所以没有配套的
 * {@code views/user/*.vue}，不要以为漏了。</p>
 *
 * <p>权限判定在 {@code UserServiceImpl} 里，不是靠路径白名单——白名单只管
 * "要不要登录"，管不了"是不是管理员"。</p>
 */
@Tag(name = "用户管理", description = "分页查询与账号启停，仅管理员")
@RestController
@RequestMapping("/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @Operation(summary = "用户分页列表", description = "支持按登录名/姓名/学号模糊搜索，可按角色与状态过滤")
    @GetMapping
    public Result<PageVO<UserVO>> page(@Valid UserQuery query) {
        return Result.ok(userService.page(query));
    }

    @Operation(summary = "启用/禁用账号", description = "不允许禁用自己，也不允许禁掉最后一个启用中的管理员")
    @PatchMapping("/{id}/status")
    public Result<Void> updateStatus(@PathVariable Long id, @Valid @RequestBody UserStatusDTO dto) {
        userService.updateStatus(id, dto.getStatus());
        return Result.ok(dto.getStatus() == 1 ? "账号已启用" : "账号已禁用", null);
    }
}
