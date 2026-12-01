package com.lecturesignplatform.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import lombok.Getter;

/**
 * 系统角色。数据库 {@code sys_user.role_code} 存 {@link #code} 的整数值。
 *
 * <p>三种角色的权限边界：</p>
 * <ul>
 *   <li>{@link #STUDENT}：浏览讲座、报名/取消、候补、签到、评价自己的记录</li>
 *   <li>{@link #ORGANIZER}：发布/编辑自己创建的讲座、核销签到、查看本场统计</li>
 *   <li>{@link #ADMIN}：用户与角色管理、全站数据、全局统计</li>
 * </ul>
 *
 * <p>新增角色必须同时改：本枚举、{@code sys_role} 种子数据、前端路由 meta.roles。</p>
 */
@Getter
public enum Role {

    STUDENT(1, "学生"),
    ORGANIZER(2, "主办方"),
    ADMIN(3, "管理员");

    @EnumValue
    private final int code;
    private final String desc;

    Role(int code, String desc) {
        this.code = code;
        this.desc = desc;
    }

    public static Role of(int code) {
        for (Role role : values()) {
            if (role.code == code) {
                return role;
            }
        }
        throw new IllegalArgumentException("未知角色码: " + code);
    }
}
