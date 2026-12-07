package com.lecturesignplatform.auth.service;

import com.lecturesignplatform.auth.dto.UserQuery;
import com.lecturesignplatform.auth.vo.UserVO;
import com.lecturesignplatform.common.result.PageVO;

/**
 * 用户管理服务（owner: zjx）。
 *
 * <p>与 {@link AuthService} 的分界：{@code AuthService} 处理"我是谁"，
 * 这里处理"管别人"。两者共用 {@code sys_user} 表，但权限要求不同——
 * 本接口全部要求管理员角色，判定写在实现类里而不是 Controller。</p>
 */
public interface UserService {

    /** 用户分页列表，仅管理员可用 */
    PageVO<UserVO> page(UserQuery query);

    /** 启用/禁用账号，仅管理员可用；不允许禁用自己，也不允许禁掉最后一个启用的管理员 */
    void updateStatus(Long id, Integer status);
}
