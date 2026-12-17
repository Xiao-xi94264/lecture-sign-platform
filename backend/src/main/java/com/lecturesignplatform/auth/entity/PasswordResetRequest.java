package com.lecturesignplatform.auth.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 忘记密码申请单，对应表 {@code password_reset_request}。
 *
 * <p><b>为什么不在登录页直接给"重置密码"按钮：</b>登录页是免登录接口，任何知道学号的人
 * 都能调到。如果那个接口能直接把密码改掉，等于把全站账号送给任何一个会打字的人。
 * 所以流程拆成两段：学生只能"提交申请"，真正把密码改回初始值的动作在管理员端，
 * 由管理员核对学号与姓名是否对得上之后执行。</p>
 *
 * <p>状态：0 待审核 / 1 已重置 / 2 已拒绝。已处理的单子不再改，保留作为审计凭证。</p>
 */
@Data
@TableName("password_reset_request")
public class PasswordResetRequest {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 学号，同时也是登录名（本平台学生账号用学号注册） */
    private String studentNo;

    /** 姓名，供管理员核对 */
    private String realName;

    /** 联系方式（手机或邮箱），便于管理员线下核实 */
    private String contact;

    /** 申请说明 */
    private String reason;

    /** 0 待审核 / 1 已重置 / 2 已拒绝 */
    private Integer status;

    /** 管理员处理备注 */
    private String remark;

    /** 处理人 ID */
    private Long handlerId;

    /** 处理时间 */
    private LocalDateTime handleTime;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}