package com.lecturesignplatform.feedback.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 讲座评价（表 {@code feedback}）。
 *
 * <p>一条有效报名记录对应一条评价，唯一键 {@code (registration_id, deleted)}；
 * 评分 {@code score} 限定 1-5（数据库 CHECK 约束 + Service 层双重校验）。
 * {@code anonymous} 为 1 时，列表与统计展示不暴露评价人。</p>
 */
@Data
@TableName("feedback")
public class Feedback {

    /** 主键（雪花算法生成） */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 报名记录 ID，关联 registration.id（核心关联键） */
    private Long registrationId;

    /** 讲座 ID（冗余，按讲座均分统计/列表用） */
    private Long lectureId;

    /** 评分，1-5 分 */
    private Integer score;

    /** 评语，可空（允许只打分不写评语） */
    private String content;

    /** 是否匿名：0 否 1 是；匿名时列表不展示评价人 */
    private Integer anonymous;

    @TableField(value = "create_time", fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(value = "update_time", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    /** 逻辑删除：0 正常 1 已删除 */
    @TableLogic
    private Integer deleted;
}
