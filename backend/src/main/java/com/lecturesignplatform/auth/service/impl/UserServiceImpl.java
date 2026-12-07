package com.lecturesignplatform.auth.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lecturesignplatform.auth.dto.UserQuery;
import com.lecturesignplatform.auth.entity.User;
import com.lecturesignplatform.auth.mapper.UserMapper;
import com.lecturesignplatform.auth.service.UserService;
import com.lecturesignplatform.auth.vo.UserVO;
import com.lecturesignplatform.common.context.UserContext;
import com.lecturesignplatform.common.enums.Role;
import com.lecturesignplatform.common.exception.BizException;
import com.lecturesignplatform.common.result.PageVO;
import com.lecturesignplatform.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;

/**
 * 用户管理服务实现。
 *
 * <p>所有方法首行都做管理员判定。不放在拦截器里，是因为"哪些路径需要管理员"
 * 属于业务规则，写在拦截器里会变成一张越写越长的路径表，改一个接口就要改两处。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {

    private static final int STATUS_ENABLED = 1;
    private static final int STATUS_DISABLED = 0;

    private final UserMapper userMapper;

    @Override
    public PageVO<UserVO> page(UserQuery query) {
        requireAdmin();

        LambdaQueryWrapper<User> wrapper = Wrappers.<User>lambdaQuery();
        if (StringUtils.hasText(query.getKeyword())) {
            String keyword = query.getKeyword().trim();
            // and(...) 把三个 like 包成一组，避免和后面的 eq 条件按 AND 平铺后
            // 变成 "keyword 命中用户名 OR 命中姓名 OR (命中学号 AND 角色=1)" 这种错逻辑
            wrapper.and(w -> w.like(User::getUsername, keyword)
                    .or().like(User::getRealName, keyword)
                    .or().like(User::getStudentNo, keyword));
        }
        if (query.getRoleCode() != null) {
            wrapper.eq(User::getRoleCode, query.getRoleCode());
        }
        if (query.getStatus() != null) {
            wrapper.eq(User::getStatus, query.getStatus());
        }
        wrapper.orderByDesc(User::getCreateTime).orderByAsc(User::getId);

        Page<User> page = Page.of(query.getPage(), query.getPageSize());
        IPage<User> result = userMapper.selectPage(page, wrapper);
        return PageVO.of(result, UserVO::of);
    }

    @Override
    public void updateStatus(Long id, Integer status) {
        requireAdmin();

        Long currentUserId = UserContext.currentUserId();
        if (currentUserId.equals(id)) {
            // 禁用自己会让当前会话立刻失去后续操作能力（下一个请求的 token 虽然有效，
            // 但登录接口会拒绝），演示现场很容易误点成"系统卡住"
            throw new BizException(ResultCode.PARAM_ERROR, "不能修改自己的账号状态");
        }

        User target = userMapper.selectById(id);
        if (target == null) {
            throw new BizException(ResultCode.USER_NOT_FOUND);
        }

        if (status == STATUS_DISABLED && Integer.valueOf(Role.ADMIN.getCode()).equals(target.getRoleCode())) {
            // 兜底：禁掉最后一个可用管理员，等于把系统锁死，之后没人能进后台解锁
            Long enabledAdmins = userMapper.selectCount(Wrappers.<User>lambdaQuery()
                    .eq(User::getRoleCode, Role.ADMIN.getCode())
                    .eq(User::getStatus, STATUS_ENABLED));
            if (enabledAdmins != null && enabledAdmins <= 1) {
                throw new BizException(ResultCode.PARAM_ERROR, "系统至少需要保留一个启用中的管理员");
            }
        }

        if (Integer.valueOf(status).equals(target.getStatus())) {
            // 状态没变，不写库，避免产生一条无意义的 update_time 变更
            return;
        }

        userMapper.update(null, Wrappers.<User>lambdaUpdate()
                .eq(User::getId, id)
                .set(User::getStatus, status)
                .set(User::getUpdateTime, LocalDateTime.now()));
        log.info("账号状态变更 id={} status={} 操作人={}", id, status, currentUserId);
    }

    /** 非管理员直接 40004。管理员身份从 token 里的 roleCode 来，不需要回表 */
    private void requireAdmin() {
        if (!UserContext.isAdmin()) {
            throw new BizException(ResultCode.FORBIDDEN);
        }
    }
}
