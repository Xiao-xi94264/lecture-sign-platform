package com.lecturesignplatform.auth.service;

import com.lecturesignplatform.auth.dto.LoginDTO;
import com.lecturesignplatform.auth.dto.PasswordDTO;
import com.lecturesignplatform.auth.dto.ProfileUpdateDTO;
import com.lecturesignplatform.auth.dto.RegisterDTO;
import com.lecturesignplatform.auth.vo.LoginVO;
import com.lecturesignplatform.auth.vo.UserVO;

/**
 * 账号与权限服务（owner: zjx）。
 *
 * <p>Controller 只做参数接收与结果包装，所有业务判定（密码比对、查重、状态校验）
 * 都在这一层，便于单元测试绕过 HTTP。</p>
 */
public interface AuthService {

    /** 登录：校验密码与账号状态，签发 JWT，并更新最近登录时间 */
    LoginVO login(LoginDTO dto);

    /** 自助注册：仅学生角色，角色码由服务端固定写入 */
    UserVO register(RegisterDTO dto);

    /** 当前登录用户信息（{@code GET /auth/me}），用于前端刷新页面后校验 token */
    UserVO currentUser();

    /** 修改当前用户资料，字段为 null 表示不修改 */
    UserVO updateProfile(ProfileUpdateDTO dto);

    /** 修改当前用户密码，需校验原密码 */
    void changePassword(PasswordDTO dto);

    /** 退出登录。无状态 JWT 下服务端不吊销凭证，见实现类注释 */
    void logout();
}
