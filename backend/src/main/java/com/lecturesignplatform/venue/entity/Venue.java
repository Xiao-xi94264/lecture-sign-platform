package com.lecturesignplatform.venue.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 场地（教室 / 讲堂 / 报告厅），对应表 {@code venue}。
 *
 * <p>容量那件事的落点在这里：{@link #capacity} 是场地的物理容纳人数，
 * 讲座的 {@code capacity}（名额）应当小于等于它。主办方挑场地时按容量筛选，
 * 学生看到的"剩余座位"以场地网格为准。</p>
 *
 * <p>{@link #gridRows} × {@link #gridCols} 是座位图的排布，座位行由
 * {@code VenueService.ensureSeats()} 按这个尺寸懒生成，不在 seed 里写几百行 INSERT。</p>
 *
 * @author lhg（本次新增：场地与座位）
 */
@Data
@TableName("venue")
public class Venue {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 场地名称，如「明德楼 A301」 */
    private String name;

    /** 楼栋 */
    private String building;

    /** 楼层 */
    private Integer floor;

    /** 房间号 */
    private String roomNo;

    /** 位置描述：一句话说清怎么走，如「明德楼 A 座 3 层东侧，电梯口右转第 2 间」 */
    private String locationDesc;

    /** 1 教室 2 讲堂 3 报告厅 */
    private Integer type;

    /** 可容纳人数 */
    private Integer capacity;

    /** 座位图行数 */
    private Integer gridRows;

    /** 座位图列数 */
    private Integer gridCols;

    /** 设施，逗号分隔 */
    private String facilities;

    /**
     * 教室状态：1 空闲可用、2 使用中（被排了课/讲座）、3 检修中。
     *
     * <p>只有管理员能改。主办方挑场地时只能选 1（空闲），2/3 的房间在接口层就会被拒，
     * 避免出现"教室正在检修，讲座却排进去了"。</p>
     */
    private Integer status;

    @TableLogic
    private Integer deleted;

    @TableField(value = "create_time", fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(value = "update_time", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
