package com.lecturesignplatform.auth.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lecturesignplatform.auth.entity.User;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * {@code sys_user} 的 Mapper。
 *
 * <p><b>为什么这两条 count 必须手写 SQL：</b>{@code sys_user} 的唯一键
 * {@code uk_username} / {@code uk_student_no} <b>不含 deleted 列</b>，
 * 也就是"账号逻辑删除之后，这个名字仍然被数据库锁着，不可复用"。
 * 而 BaseMapper 的所有查询都会被 MyBatis-Plus 自动追加 {@code deleted = 0}，
 * 用它做查重会得到这样的结果：已删除的 {@code zhangsan} 被判为"未占用"，
 * 插入时撞唯一键抛 {@code DuplicateKeyException}，前端看到"系统繁忙"——
 * 明明该提示"用户名已存在"。</p>
 *
 * <p>所以查重走下面两条不走逻辑删除的 SQL，把已删除账号也算作占用。
 * <b>注意：登录查用户、按 ID 查用户仍然用 BaseMapper</b>，那边必须过滤已删除，
 * 否则注销的账号还能登录。</p>
 */
public interface UserMapper extends BaseMapper<User> {

    /** 用户名占用数（含已逻辑删除的账号），用于注册查重 */
    @Select("SELECT COUNT(*) FROM sys_user WHERE username = #{username}")
    long countByUsernameIncludeDeleted(@Param("username") String username);

    /** 学号占用数（含已逻辑删除的账号），用于注册查重。调用前须判空，NULL 不算冲突 */
    @Select("SELECT COUNT(*) FROM sys_user WHERE student_no = #{studentNo}")
    long countByStudentNoIncludeDeleted(@Param("studentNo") String studentNo);
}
