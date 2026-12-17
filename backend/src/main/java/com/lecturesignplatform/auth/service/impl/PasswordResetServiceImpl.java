package com.lecturesignplatform.auth.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lecturesignplatform.auth.dto.PasswordResetApplyDTO;
import com.lecturesignplatform.auth.dto.PasswordResetQuery;
import com.lecturesignplatform.auth.entity.PasswordResetRequest;
import com.lecturesignplatform.auth.entity.User;
import com.lecturesignplatform.auth.mapper.PasswordResetRequestMapper;
import com.lecturesignplatform.auth.mapper.UserMapper;
import com.lecturesignplatform.auth.service.PasswordResetService;
import com.lecturesignplatform.auth.vo.PasswordResetVO;
import com.lecturesignplatform.common.context.UserContext;
import com.lecturesignplatform.common.exception.BizException;
import com.lecturesignplatform.common.result.PageVO;
import com.lecturesignplatform.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;

/**
 * 忘记密码申请与审核实现。
 *
 * <p><b>为什么"通过"不是简单地标记状态：</b>学生在登录页本就进不来，管理员点"通过"
 * 必须真的让他能登进去。所以通过 = 写回 BCrypt 密文 + 更新申请单状态，两件事要么都成要么都不成，
 * 因此本方法带 {@code @Transactional}。</p>
 *
 * <p>初始密码是固定值 {@value #INITIAL_PASSWORD}，学生登录后应立刻在个人中心改掉。
 * 这是学校类系统的常见做法：管理员只负责"恢复入口"，不复用、也不知晓学生自己设的密码。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PasswordResetServiceImpl implements PasswordResetService {

    /** 管理员重置后的初始密码。与演示账号种子密码一致，方便学生第一次登录 */
    public static final String INITIAL_PASSWORD = "LSP@2026";

    private static final int STATUS_PENDING = 0;
    private static final int STATUS_DONE = 1;
    private static final int STATUS_REJECTED = 2;

    private final PasswordResetRequestMapper passwordResetRequestMapper;
    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;

    @Override
    public PasswordResetVO apply(PasswordResetApplyDTO dto) {
        String studentNo = dto.getStudentNo().trim();

        // 同一学号只允许一条待审核申请：连点五下按钮不该生成五条待办给管理员
        Long pending = passwordResetRequestMapper.selectCount(Wrappers.<PasswordResetRequest>lambdaQuery()
                .eq(PasswordResetRequest::getStudentNo, studentNo)
                .eq(PasswordResetRequest::getStatus, STATUS_PENDING));
        if (pending != null && pending > 0) {
            throw new BizException(ResultCode.PASSWORD_RESET_PENDING);
        }

        PasswordResetRequest entity = new PasswordResetRequest();
        entity.setStudentNo(studentNo);
        entity.setRealName(dto.getRealName().trim());
        entity.setContact(StringUtils.hasText(dto.getContact()) ? dto.getContact().trim() : null);
        entity.setReason(StringUtils.hasText(dto.getReason()) ? dto.getReason().trim() : null);
        entity.setStatus(STATUS_PENDING);
        entity.setCreateTime(LocalDateTime.now());
        entity.setUpdateTime(LocalDateTime.now());
        passwordResetRequestMapper.insert(entity);

        log.info("收到密码重置申请 学号={} 姓名={}", studentNo, entity.getRealName());
        return PasswordResetVO.of(entity);
    }

    @Override
    public PasswordResetVO latest(String studentNo) {
        if (!StringUtils.hasText(studentNo)) {
            return null;
        }
        PasswordResetRequest latest = passwordResetRequestMapper.selectOne(
                Wrappers.<PasswordResetRequest>lambdaQuery()
                        .eq(PasswordResetRequest::getStudentNo, studentNo.trim())
                        .orderByDesc(PasswordResetRequest::getCreateTime)
                        .orderByDesc(PasswordResetRequest::getId)
                        .last("LIMIT 1"));
        return PasswordResetVO.of(latest);
    }

    @Override
    public PageVO<PasswordResetVO> page(PasswordResetQuery query) {
        requireAdmin();
        LambdaQueryWrapper<PasswordResetRequest> wrapper = Wrappers.<PasswordResetRequest>lambdaQuery();
        if (StringUtils.hasText(query.getKeyword())) {
            String keyword = query.getKeyword().trim();
            wrapper.and(w -> w.like(PasswordResetRequest::getStudentNo, keyword)
                    .or().like(PasswordResetRequest::getRealName, keyword));
        }
        if (query.getStatus() != null) {
            wrapper.eq(PasswordResetRequest::getStatus, query.getStatus());
        }
        // 待审核的排最前：管理员进页面就该看到需要动手的那几条
        wrapper.orderByAsc(PasswordResetRequest::getStatus).orderByDesc(PasswordResetRequest::getCreateTime);
        IPage<PasswordResetRequest> result = passwordResetRequestMapper.selectPage(
                Page.of(query.getPage(), query.getPageSize()), wrapper);
        return PageVO.of(result, PasswordResetVO::of);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(rollbackFor = Exception.class)
    public String approve(Long id) {
        requireAdmin();
        PasswordResetRequest request = passwordResetRequestMapper.selectById(id);
        if (request == null) {
            throw new BizException(ResultCode.NOT_FOUND, "申请单不存在");
        }
        if (!Integer.valueOf(STATUS_PENDING).equals(request.getStatus())) {
            throw new BizException(ResultCode.PASSWORD_RESET_HANDLED);
        }

        User user = userMapper.selectOne(Wrappers.<User>lambdaQuery()
                .eq(User::getStudentNo, request.getStudentNo()));
        if (user == null) {
            // 学号还没注册：不应该"通过"，否则申请单变成"已重置"但没人能登录
            throw new BizException(ResultCode.USER_NOT_FOUND, "该学号没有注册账号，请先让学生注册再来重置");
        }

        LocalDateTime now = LocalDateTime.now();
        userMapper.update(null, Wrappers.<User>lambdaUpdate()
                .eq(User::getId, user.getId())
                .set(User::getPassword, passwordEncoder.encode(INITIAL_PASSWORD))
                .set(User::getUpdateTime, now));

        passwordResetRequestMapper.update(null, Wrappers.<PasswordResetRequest>lambdaUpdate()
                .eq(PasswordResetRequest::getId, id)
                .eq(PasswordResetRequest::getStatus, STATUS_PENDING)
                .set(PasswordResetRequest::getStatus, STATUS_DONE)
                .set(PasswordResetRequest::getHandlerId, UserContext.currentUserId())
                .set(PasswordResetRequest::getHandleTime, now)
                .set(PasswordResetRequest::getUpdateTime, now)
                .set(PasswordResetRequest::getRemark, "已重置为初始密码"));

        log.info("管理员重置密码 学号={} 操作人={}", request.getStudentNo(), UserContext.currentUserId());
        return INITIAL_PASSWORD;
    }

    @Override
    public void reject(Long id, String remark) {
        requireAdmin();
        PasswordResetRequest request = passwordResetRequestMapper.selectById(id);
        if (request == null) {
            throw new BizException(ResultCode.NOT_FOUND, "申请单不存在");
        }
        if (!Integer.valueOf(STATUS_PENDING).equals(request.getStatus())) {
            throw new BizException(ResultCode.PASSWORD_RESET_HANDLED);
        }
        LocalDateTime now = LocalDateTime.now();
        passwordResetRequestMapper.update(null, Wrappers.<PasswordResetRequest>lambdaUpdate()
                .eq(PasswordResetRequest::getId, id)
                .eq(PasswordResetRequest::getStatus, STATUS_PENDING)
                .set(PasswordResetRequest::getStatus, STATUS_REJECTED)
                .set(PasswordResetRequest::getHandlerId, UserContext.currentUserId())
                .set(PasswordResetRequest::getHandleTime, now)
                .set(PasswordResetRequest::getUpdateTime, now)
                .set(PasswordResetRequest::getRemark,
                        StringUtils.hasText(remark) ? remark.trim() : "管理员已拒绝"));
        log.info("管理员拒绝密码重置 学号={} 操作人={}", request.getStudentNo(), UserContext.currentUserId());
    }

    private void requireAdmin() {
        if (!UserContext.isAdmin()) {
            throw new BizException(ResultCode.FORBIDDEN);
        }
    }
}