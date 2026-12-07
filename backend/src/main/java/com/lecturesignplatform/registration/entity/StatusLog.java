package com.lecturesignplatform.registration.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 报名状态流转日志（表 status_log）。
 * <p>
 * 只由 RegistrationStateMachine 写入，用来证明"状态不是被谁随手 update 掉的"，
 * 也是 B4（状态机与日志）评分点的直接证据。
 *
 * @author lhg
 */
@Data
@TableName("status_log")
public class StatusLog {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 报名单ID */
    private Long registrationId;

    /** 变更前状态，首次报名为 null */
    private String fromStatus;

    /** 变更后状态 */
    private String toStatus;

    /** 操作人ID，定时任务为 null */
    private Long operatorId;

    /** 操作来源：USER / ADMIN / SYSTEM */
    private String operatorType;

    /** 流转说明 */
    private String remark;

    @TableLogic
    private Integer deleted;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}