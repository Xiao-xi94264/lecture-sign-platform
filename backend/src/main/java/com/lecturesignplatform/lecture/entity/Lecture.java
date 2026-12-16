package com.lecturesignplatform.lecture.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 讲座，对应表 {@code lecture}。
 *
 * <p><b>本表是三个域的公共依赖：</b>报名（lhg）要读 {@code status / start_time / end_time /
 * capacity / location / title}，签到（lqk）要读 {@code sign_code}。所以这里的列名和语义
 * <b>不能随意改</b>，改一次等于同时改两个人的代码。</p>
 *
 * <p><b>三个对齐点：</b></p>
 * <ol>
 *   <li>{@link #status} 存 int code，对应 {@code LectureStatus} 的 6 态。
 *       报名域拿到的是字符串（{@code "PUBLISHED"}），转换必须在适配层用
 *       {@code LectureStatus.ofNullable(code).name()} 做，不能直接把数字传出去。</li>
 *   <li>{@link #capacity} 为 0 或负数表示不限名额，与 {@code LectureBrief.unlimited()} 同口径。</li>
 *   <li>{@link #signCode} 只在发布时生成，未发布为 {@code null}；它没有唯一键，
 *       所以生成逻辑必须自己做一次查重（见 {@code SignCodeGenerator}）。</li>
 * </ol>
 *
 * <p>为什么用 {@code Integer status} 而不是 {@code LectureStatus} 枚举：与
 * {@code User.roleCode} 保持一致，让 Mapper 里可能出现的手写 SQL 不必关心类型处理器。
 * 转换集中在一处（{@code LectureVO.of} 与状态机），不散落。</p>
 */
@Data
@TableName("lecture")
public class Lecture {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 讲座标题 */
    private String title;

    /** 主讲人姓名 */
    private String speaker;

    /** 主讲人头衔，如"教授""高级工程师" */
    private String speakerTitle;

    /** 主办方/创建人，逻辑关联 {@code sys_user.id}，不建物理外键 */
    private Long organizerId;

    /**
     * 分类 ID，物理外键 → {@code lecture_category.id}（域内，见 ADR-0002）。
     *
     * <p>可空：历史讲座或未选择分类时允许为空，列表页显示「未分类」。
     * 数据库侧 {@code ON DELETE SET NULL}：分类行被真删除时讲座不会跟着消失，
     * 只是退化成未分类——比级联删掉讲座安全得多。</p>
     */
    private Long categoryId;

    /** 举办地点 */
    private String location;

    /**
     * 场地 ID，物理外键 → {@code venue.id}（2026-12-10 新增）。
     *
     * <p>可空：历史讲座只写了 {@link #location} 文本。非空时容量与座位以场地为准，
     * 学生可以按场地座位图选座。</p>
     */
    private Long venueId;

    /** 开始时间。报名开放判定依赖它，不可为 null */
    private LocalDateTime startTime;

    /** 结束时间，必须晚于 startTime */
    private LocalDateTime endTime;

    /** 名额：0 或负数表示不限 */
    private Integer capacity;

    /** 状态 int code：0 草稿 1 已发布 2 已截止 3 进行中 4 已结束 5 已归档 */
    private Integer status;

    /** 签到码，PUBLISHED 时生成，供签到域核销 */
    private String signCode;

    /** 封面图 URL */
    private String coverUrl;

    /** 讲座简介 */
    private String description;

    @TableLogic
    private Integer deleted;

    @TableField(value = "create_time", fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(value = "update_time", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
