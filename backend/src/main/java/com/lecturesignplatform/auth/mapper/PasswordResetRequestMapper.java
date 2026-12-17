package com.lecturesignplatform.auth.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lecturesignplatform.auth.entity.PasswordResetRequest;

/**
 * {@code password_reset_request} 的 Mapper。
 *
 * <p>没有手写 SQL：这张表没有逻辑删除列，也用不到"含已删除"的查重，
 * BaseMapper 的 lambda 查询足够。</p>
 */
public interface PasswordResetRequestMapper extends BaseMapper<PasswordResetRequest> {
}