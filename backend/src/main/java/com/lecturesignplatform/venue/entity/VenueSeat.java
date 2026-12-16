package com.lecturesignplatform.venue.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 座位，对应表 {@code venue_seat}。
 *
 * <p>唯一键 {@code uk_venue_seat(venue_id, seat_no)} 是并发选座的最后一道防线：
 * 两个请求同时选同一个座位时，后到者直接撞键报错，而不是靠"先查再插"的竞态窗口。</p>
 *
 * @author lhg
 */
@Data
@TableName("venue_seat")
public class VenueSeat {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long venueId;

    /** 座位号，如 A1 / B12 */
    private String seatNo;

    /** 行号，从 1 开始 */
    private Integer rowNo;

    /** 列号，从 1 开始 */
    private Integer colNo;

    /** 前区 / 中区 / 后区 */
    private String zone;

    /** 位置描述，如 A区12排13列（给学生看的口语化坐标） */
    private String positionDesc;

    /** 1 普通 2 靠过道 3 无障碍 */
    private Integer seatType;

    /** 1 可选 0 停用 */
    private Integer status;

    @TableField(value = "create_time", fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
