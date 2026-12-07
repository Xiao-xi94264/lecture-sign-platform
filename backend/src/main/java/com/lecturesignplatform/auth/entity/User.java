package com.lecturesignplatform.auth.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 平台用户，对应表 {@code sys_user}。
 *
 * <p><b>学生 / 主办方 / 管理员共用一张表</b>，靠 {@link #roleCode} 区分（单角色模型）。
 * 不建 {@code sys_user_role} 关联表：本项目一个账号只有一个角色，
 * 多对多的表结构会带来无收益的联表成本。</p>
 *
 * <p><b>三个容易踩的点：</b></p>
 * <ol>
 *   <li>{@link #password} 加了 {@code @JsonIgnore}。即便某个接口手滑直接返回实体，
 *       密码哈希也不会被序列化出去。这是纵深防御——正常路径必须走 {@code UserVO}。</li>
 *   <li>唯一键 {@code uk_username}、{@code uk_student_no} <b>不含 deleted</b>，
 *       所以"查重"不能复用 BaseMapper（它会自动拼 {@code deleted = 0}），
 *       见 {@code UserMapper} 里的手写 count。</li>
 *   <li>{@link #deleted} 标了 {@code @TableLogic}，与 {@code application.yml} 的全局
 *       逻辑删除配置一致；显式标注是为了让读代码的人一眼看到这个字段参与查询条件。</li>
 * </ol>
 */
@Data
@TableName("sys_user")
public class User {

    /** 雪花 ID，由 MyBatis-Plus 的 assign_id 生成（不依赖数据库自增） */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 登录名，唯一。逻辑删除后不可复用，避免历史报名单指向歧义 */
    private String username;

    /** BCrypt 密文（{@code $2a$10$} 开头，60 字符）。绝不外传 */
    @JsonIgnore
    private String password;

    /** 真实姓名 */
    private String realName;

    /**
     * 角色码：1 学生 / 2 主办方 / 3 管理员，对应 {@code Role} 枚举。
     * 存 int 而不是枚举类型，是为了让 Mapper 里手写 SQL 不用关心类型处理器。
     */
    private Integer roleCode;

    /** 学号，学生必填、教师/管理员为 NULL。唯一索引允许多个 NULL */
    private String studentNo;

    /** 学院 */
    private String college;

    /** 班级，如"软工2402" */
    private String className;

    /** 手机号 */
    private String phone;

    /** 邮箱 */
    private String email;

    /** 头像 URL */
    private String avatar;

    /** 账号状态：1 启用 / 0 禁用（禁用后登录直接拒绝，已签发的 token 仍有效直到过期） */
    private Integer status;

    /** 最近一次登录成功的时间 */
    private LocalDateTime lastLoginTime;

    /** 逻辑删除：0 正常 / 1 已删除 */
    @TableLogic
    private Integer deleted;

    @TableField(value = "create_time", fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(value = "update_time", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
