package com.lecturesignplatform.registration.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.lecturesignplatform.common.enums.RegistrationStatus;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 报名单实体（表 registration）。
 * <p>
 * 状态字段一律用 {@link RegistrationStatus} 枚举，落库为枚举名（VARCHAR）。
 * 任何状态的写入都必须经过 RegistrationStateMachine.transit()，本类只负责承载数据。
 *
 * @author lhg
 */
@Data
@TableName("registration")
public class Registration {

    /** 主键，雪花ID（ASSIGN_ID），禁止自增 */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 讲座ID，逻辑外键 → lecture.id */
    private Long lectureId;

    /** 报名用户ID，逻辑外键 → sys_user.id */
    private Long userId;

    /** 报名单状态 */
    private RegistrationStatus status;

    /** 候补序号，仅 WAITLISTED 有值，1 为队首；转正后置 NULL */
    private Integer queueNo;

    /**
     * 座位号，如 A1；{@code null} 表示未选座（2026-12-10 新增）。
     *
     * <p>与 {@code lecture_id} 组成唯一键 {@code uk_lecture_seat}，
     * 并发选座时由数据库兜底，见 {@code SeatService}。</p>
     */
    private String seatNo;

    /** 座位来源：SELF 自选 / RANDOM 系统随机 / null 未分配 */
    private String seatAssignType;

    /** 报名提交时间，候补排序与未签到判定的基准 */
    private LocalDateTime appliedAt;

    /** 审核人ID（管理员 / 主讲人） */
    private Long approvedBy;

    /** 审核时间 */
    private LocalDateTime approvedAt;

    /** 备注：取消原因 / 未签到说明 / 转正原因 */
    private String remark;

    /** 逻辑删除，0 正常 1 删除 */
    @TableLogic
    private Integer deleted;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}