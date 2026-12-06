package com.lecturesignplatform.checkin.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 签到核销记录（表 {@code checkin_record}）。
 *
 * <p>一条有效报名记录对应一条签到记录，唯一键 {@code (registration_id, deleted)}。
 * 关联主体是 {@code registration_id}（报名记录），{@code lecture_id} 为冗余列，
 * 仅用于按讲座维度聚合统计与列表展示。</p>
 */
@Data
@TableName("checkin_record")
public class CheckinRecord {

    /** 主键（雪花算法生成） */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 报名记录 ID，关联 registration.id（核心关联键） */
    private Long registrationId;

    /** 讲座 ID（冗余，按讲座统计/列表用） */
    private Long lectureId;

    /** 本次核销使用的签到码（审计留存，自助签到可为空） */
    private String checkinCode;

    /** 签到时间 */
    private LocalDateTime checkinTime;

    /** 签到方式：1 自助签到 2 主讲人手动核销 3 批量核销 */
    private Integer checkinMethod;

    /** 核销操作人 ID（主讲人/管理员）；学生自助签到为空 */
    private Long operatorId;

    @TableField(value = "create_time", fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(value = "update_time", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    /** 逻辑删除：0 正常 1 已删除 */
    @TableLogic
    private Integer deleted;
}
