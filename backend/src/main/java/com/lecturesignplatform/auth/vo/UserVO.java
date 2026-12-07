package com.lecturesignplatform.auth.vo;

import com.lecturesignplatform.auth.entity.User;
import com.lecturesignplatform.common.enums.Role;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户信息出参。<b>全项目对外暴露用户信息一律走这个 VO，不要直接返回 {@code User} 实体。</b>
 *
 * <p>实体上有 {@code @JsonIgnore} 兜底密码字段，但实体的列集合会随表结构变化
 * （比如以后加 {@code remark}、{@code id_card}），直接返回实体等于把新列无条件公开。
 * VO 的字段是显式白名单，加列不会自动泄漏。</p>
 */
@Data
@Schema(description = "用户信息")
public class UserVO {

    @Schema(description = "用户 ID")
    private Long id;

    @Schema(description = "登录名")
    private String username;

    @Schema(description = "真实姓名")
    private String realName;

    @Schema(description = "角色码：1 学生 2 主办方 3 管理员")
    private Integer roleCode;

    @Schema(description = "角色名，由 roleCode 翻译而来，前端直接展示")
    private String roleName;

    @Schema(description = "学号，非学生为 null")
    private String studentNo;

    @Schema(description = "学院")
    private String college;

    @Schema(description = "班级")
    private String className;

    @Schema(description = "手机号")
    private String phone;

    @Schema(description = "邮箱")
    private String email;

    @Schema(description = "头像 URL")
    private String avatar;

    @Schema(description = "账号状态：1 启用 0 禁用")
    private Integer status;

    @Schema(description = "最近登录时间")
    private LocalDateTime lastLoginTime;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    /**
     * 实体转 VO。
     *
     * <p>{@code roleName} 用 {@link Role#ofNullable(Integer)} 翻译：库里出现历史脏码时
     * 顶多前端少显示一个角色名，不至于整个接口抛异常。</p>
     */
    public static UserVO of(User user) {
        if (user == null) {
            return null;
        }
        UserVO vo = new UserVO();
        vo.setId(user.getId());
        vo.setUsername(user.getUsername());
        vo.setRealName(user.getRealName());
        vo.setRoleCode(user.getRoleCode());
        Role role = Role.ofNullable(user.getRoleCode());
        vo.setRoleName(role == null ? null : role.getDesc());
        vo.setStudentNo(user.getStudentNo());
        vo.setCollege(user.getCollege());
        vo.setClassName(user.getClassName());
        vo.setPhone(user.getPhone());
        vo.setEmail(user.getEmail());
        vo.setAvatar(user.getAvatar());
        vo.setStatus(user.getStatus());
        vo.setLastLoginTime(user.getLastLoginTime());
        vo.setCreateTime(user.getCreateTime());
        return vo;
    }
}
