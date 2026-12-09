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
 * 讲座分类字典，对应表 {@code lecture_category}。
 *
 * <p><b>为什么单独建表而不是在 {@code lecture} 上放一个 {@code category VARCHAR(32)}：</b>
 * 分类会被用于筛选、统计分组，写在讲座行里意味着改名要更新全表、拼错一个字母就多出一个
 * 永不匹配的"新分类"。字典表 + 外键让分类名称只有一处真相。</p>
 *
 * <p><b>为什么固定 6 条、不参与百万造数：</b>分类是业务枚举而非业务数据，行数增长没有意义；
 * 百万级的 {@code lecture} 全部指向这 6 行，反而能演示"小字典表 + 大事实表"的典型索引形态
 * （{@code idx_category} 的选择性很低，优化器会优先走 {@code idx_status_start}）。</p>
 *
 * <p>与 {@code lecture} 同属 01 分片、同 owner，所以按 ADR-0002 建<b>物理外键</b>。</p>
 */
@Data
@TableName("lecture_category")
public class LectureCategory {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 分类编码，大写英文，唯一。一旦对外发布就不要改：前端可能拿它做图标/配色映射 */
    private String code;

    /** 分类名称，页面展示用 */
    private String name;

    /** 排序号，越小越靠前；相同排序号按 id 兜底，保证分页顺序稳定 */
    private Integer sortNo;

    @TableLogic
    private Integer deleted;

    @TableField(value = "create_time", fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(value = "update_time", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
