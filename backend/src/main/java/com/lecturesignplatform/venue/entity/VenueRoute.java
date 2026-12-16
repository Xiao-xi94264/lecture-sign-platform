package com.lecturesignplatform.venue.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 场地安全路线，对应表 {@code venue_route}。
 *
 * <p>{@link #pathJson} 存的是一串归一化坐标 {@code "10,96;10,84;28,66"}（画布 0~100，
 * x 向右 y 向下），前端用 SVG 折线直接连起来画。为什么不存图片：
 * 一是没有真实平面图素材，二是折线能跟着座位图一起缩放、还能高亮某一条路线。</p>
 *
 * @author lhg
 */
@Data
@TableName("venue_route")
public class VenueRoute {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long venueId;

    /** ENTRY 入场 / SEAT 入座 / EXIT 退场 / EMERGENCY 紧急疏散 / TOILET 洗手间 */
    private String routeType;

    /** 路线名称 */
    private String name;

    /** 文字指引 */
    private String direction;

    /** 折线坐标 "x1,y1;x2,y2;..." */
    private String pathJson;

    /** 路线颜色 */
    private String color;

    /** 同类排序 */
    private Integer sort;

    /** 1 启用 0 停用 */
    private Integer status;

    @TableField(value = "create_time", fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
