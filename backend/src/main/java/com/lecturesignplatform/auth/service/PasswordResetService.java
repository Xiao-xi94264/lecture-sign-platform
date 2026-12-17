package com.lecturesignplatform.auth.service;

import com.lecturesignplatform.auth.dto.PasswordResetApplyDTO;
import com.lecturesignplatform.auth.dto.PasswordResetQuery;
import com.lecturesignplatform.auth.vo.PasswordResetVO;
import com.lecturesignplatform.common.result.PageVO;

/**
 * 忘记密码申请与审核。
 *
 * <p>学生侧只有"提交"和"查自己最新一条"两个动作，且都免登录；
 * 管理员侧是"分页 + 通过（重置为初始密码）+ 拒绝"。</p>
 */
public interface PasswordResetService {

    /** 学生提交申请。同一学号存在待审核申请时拒绝重复提交 */
    PasswordResetVO apply(PasswordResetApplyDTO dto);

    /** 学生查自己最新一条申请，没有则返回 null（免登录，只回状态不回敏感信息） */
    PasswordResetVO latest(String studentNo);

    /** 管理员分页查询 */
    PageVO<PasswordResetVO> page(PasswordResetQuery query);

    /** 管理员通过：把该学号账号的密码重置为初始密码，返回初始密码明文供页面提示 */
    String approve(Long id);

    /** 管理员拒绝 */
    void reject(Long id, String remark);
}