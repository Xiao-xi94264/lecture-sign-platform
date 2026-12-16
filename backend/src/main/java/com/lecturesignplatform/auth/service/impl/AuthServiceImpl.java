package com.lecturesignplatform.auth.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.lecturesignplatform.auth.dto.LoginDTO;
import com.lecturesignplatform.auth.dto.PasswordDTO;
import com.lecturesignplatform.auth.dto.ProfileUpdateDTO;
import com.lecturesignplatform.auth.dto.RegisterDTO;
import com.lecturesignplatform.auth.entity.User;
import com.lecturesignplatform.auth.mapper.UserMapper;
import com.lecturesignplatform.auth.service.AuthService;
import com.lecturesignplatform.auth.vo.LoginVO;
import com.lecturesignplatform.auth.vo.UserVO;
import com.lecturesignplatform.common.context.LoginUser;
import com.lecturesignplatform.common.context.UserContext;
import com.lecturesignplatform.common.enums.Role;
import com.lecturesignplatform.common.exception.BizException;
import com.lecturesignplatform.common.result.ResultCode;
import com.lecturesignplatform.common.util.JwtUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;

/**
 * 账号与权限服务实现。
 *
 * <p><b>本类不标 {@code @Transactional}</b>：所有方法都是"单条写 + 单条读"，
 * 没有跨表的原子性需求。给只写一行的登录方法套事务，只会白白多一次
 * {@code set autocommit=0} / {@code commit} 往返。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    /** 启用状态的字面值，与 {@code sys_user.status} 的 1 对齐 */
    private static final int STATUS_ENABLED = 1;

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;

    @Override
    public LoginVO login(LoginDTO dto) {
        User user = userMapper.selectOne(
                Wrappers.<User>lambdaQuery().eq(User::getUsername, dto.getUsername().trim()));

        // 用户不存在与密码错误返回同一个错误码：能区分就等于送了一个用户名枚举接口出去
        if (user == null
                || !passwordEncoder.matches(normalizeInput(dto.getPassword()), user.getPassword())) {
            throw new BizException(ResultCode.LOGIN_FAILED);
        }

        // 密码验证通过之后才判禁用。反过来的话，任何人不输对密码也能探出"这个账号被禁用"，
        // 属于信息泄露；而且对正常用户来说，"密码错"比"账号被禁用"更该优先提示
        if (!Integer.valueOf(STATUS_ENABLED).equals(user.getStatus())) {
            throw new BizException(ResultCode.ACCOUNT_DISABLED);
        }

        LocalDateTime now = LocalDateTime.now();
        userMapper.update(null, Wrappers.<User>lambdaUpdate()
                .eq(User::getId, user.getId())
                .set(User::getLastLoginTime, now)
                .set(User::getUpdateTime, now));
        user.setLastLoginTime(now);

        LoginUser loginUser = new LoginUser(
                user.getId(), user.getUsername(), user.getRoleCode(), user.getRealName());
        String token = jwtUtil.generate(loginUser);
        log.info("用户登录成功 id={} username={} role={}",
                user.getId(), user.getUsername(), user.getRoleCode());
        return new LoginVO(token, "Bearer", jwtUtil.getExpireSeconds(), UserVO.of(user));
    }

    @Override
    public UserVO register(RegisterDTO dto) {
        // 查重必须用"含已删除"的 count：uk_username 不含 deleted 列，
        // 用 BaseMapper 的查询会自动过滤 deleted=0，把已注销的同名账号当成"没人用"
        if (userMapper.countByUsernameIncludeDeleted(dto.getUsername()) > 0) {
            throw new BizException(ResultCode.USERNAME_DUPLICATE);
        }
        if (StringUtils.hasText(dto.getStudentNo())
                && userMapper.countByStudentNoIncludeDeleted(dto.getStudentNo()) > 0) {
            throw new BizException(ResultCode.STUDENT_NO_DUPLICATE);
        }

        User user = new User();
        user.setUsername(dto.getUsername());
        user.setPassword(passwordEncoder.encode(dto.getPassword()));
        user.setRealName(dto.getRealName());
        // 角色固定为学生，不接受请求体传值，否则等于开放"注册成管理员"
        user.setRoleCode(Role.STUDENT.getCode());
        user.setStudentNo(dto.getStudentNo());
        user.setCollege(dto.getCollege());
        user.setClassName(dto.getClassName());
        user.setPhone(StringUtils.hasText(dto.getPhone()) ? dto.getPhone() : null);
        user.setEmail(StringUtils.hasText(dto.getEmail()) ? dto.getEmail() : null);
        user.setStatus(STATUS_ENABLED);
        userMapper.insert(user);

        log.info("新用户注册 id={} username={}", user.getId(), user.getUsername());
        return UserVO.of(user);
    }

    @Override
    public UserVO currentUser() {
        Long userId = UserContext.currentUserId();
        User user = userMapper.selectById(userId);
        if (user == null) {
            // token 合法但用户已被删除：让前端按"用户不存在"处理并重新登录
            throw new BizException(ResultCode.USER_NOT_FOUND, "账号不存在或已被注销，请重新登录");
        }
        return UserVO.of(user);
    }

    @Override
    public UserVO updateProfile(ProfileUpdateDTO dto) {
        Long userId = UserContext.currentUserId();

        LambdaUpdateWrapper<User> update = Wrappers.<User>lambdaUpdate().eq(User::getId, userId);
        boolean touched = false;
        if (dto.getRealName() != null) {
            update.set(User::getRealName, dto.getRealName());
            touched = true;
        }
        if (dto.getCollege() != null) {
            update.set(User::getCollege, dto.getCollege());
            touched = true;
        }
        if (dto.getClassName() != null) {
            update.set(User::getClassName, dto.getClassName());
            touched = true;
        }
        if (dto.getPhone() != null) {
            update.set(User::getPhone, dto.getPhone());
            touched = true;
        }
        if (dto.getEmail() != null) {
            update.set(User::getEmail, dto.getEmail());
            touched = true;
        }
        if (dto.getAvatar() != null) {
            update.set(User::getAvatar, dto.getAvatar());
            touched = true;
        }

        if (!touched) {
            // 一个字段都没传，直接回当前信息，省一次 UPDATE
            return currentUser();
        }

        // 手动补 update_time：走 update(null, wrapper) 时 MyBatis-Plus 不会触发
        // MetaObjectHandler.updateFill（那条链路只对实体参数生效），不补的话
        // update_time 会停留在上一次实体更新的时间，看起来像"改了但没记下来"
        update.set(User::getUpdateTime, LocalDateTime.now());
        userMapper.update(null, update);
        return currentUser();
    }

    @Override
    public void changePassword(PasswordDTO dto) {
        Long userId = UserContext.currentUserId();
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(ResultCode.USER_NOT_FOUND);
        }
        if (!passwordEncoder.matches(dto.getOldPassword(), user.getPassword())) {
            throw new BizException(ResultCode.OLD_PASSWORD_ERROR);
        }
        if (dto.getNewPassword().equals(dto.getOldPassword())) {
            throw new BizException(ResultCode.PARAM_ERROR, "新密码不能与原密码相同");
        }

        userMapper.update(null, Wrappers.<User>lambdaUpdate()
                .eq(User::getId, userId)
                .set(User::getPassword, passwordEncoder.encode(dto.getNewPassword()))
                .set(User::getUpdateTime, LocalDateTime.now()));
        log.info("用户修改密码 id={}", userId);
        // 说明：JWT 是无状态的，已经签发出去的 token 在过期前依然有效。
        // 想做到"改密后立刻踢下所有设备"，需要引入 token 版本号或黑名单表，
        // 本项目不做到这一步；前端改密成功后会主动清本地登录态并跳登录页。
    }

    /**
     * 密码输入归一化：只做“用户在中文输入法下几乎必然踩到”的两件事——
     * 去掉首尾空白（复制粘贴最容易带上），把全角字符折回半角（中文输入法打 {@code ＠} 得到的是 U+FF20，
     * 与半角 {@code @} 肉眼几乎一样，但比对必然失败）。
     *
     * <p>只动输入，不动库里的密文；也不做大小写折叠——大小写是密码的一部分，
     * 折叠等于悄悄降低了密码强度。</p>
     */
    private static String normalizeInput(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.strip();
        StringBuilder sb = new StringBuilder(trimmed.length());
        for (char c : trimmed.toCharArray()) {
            if (c == '\u3000') {                    // 全角空格
                sb.append(' ');
            } else if (c >= '\uFF01' && c <= '\uFF5E') {   // 全角 ASCII 可见字符
                sb.append((char) (c - 0xFEE0));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    @Override
    public void logout() {        // 服务端没有可做的事：JWT 自包含，不存会话表，也就无法单点吊销。
        // 这里只留日志，真正的"退出"是前端清掉 localStorage 里的 token。
        // 答辩若被问"登出怎么实现的"，按这句话回答，不要含糊说"删了服务端的 session"。
        LoginUser user = UserContext.get();
        log.info("用户退出登录（无状态 JWT，服务端不吊销凭证）id={}", user == null ? null : user.id());
    }
}
