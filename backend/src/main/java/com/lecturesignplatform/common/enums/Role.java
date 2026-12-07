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

    /**
     * 宽松解析：{@code null} 或未知码返回 {@code null}，不抛异常。
     *
     * <p>与 {@code LectureStatus#ofNullable} 对称。用于「展示层要把角色码翻成中文名」
     * 这类场景——库里有历史脏码时，页面顶多少显示一个角色名，不该整个接口 500。</p>
     */
    public static Role ofNullable(Integer code) {
        if (code == null) {
            return null;
        }
        for (Role role : values()) {
            if (role.code == code) {
                return role;
            }
        }
        return null;
    }
}
