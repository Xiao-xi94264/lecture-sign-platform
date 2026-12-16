package com.lecturesignplatform.venue.vo;

import com.lecturesignplatform.venue.entity.Venue;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 场地视图对象。
 *
 * <p>对外不直接返回实体，原因和全项目一致：实体里有 {@code deleted} 这种内部字段，
 * 而且 {@code type} 是数字码，前端要的是人话（"报告厅"）。</p>
 */
@Data
public class VenueVO {

    private Long id;
    private String name;
    private String building;
    private Integer floor;
    private String roomNo;

    /** 位置描述：一句话说清怎么走 */
    private String locationDesc;

    /** 1 教室 2 讲堂 3 报告厅 */
    private Integer type;

    /** 类型中文名，前端直接显示 */
    private String typeName;

    private Integer capacity;
    private Integer gridRows;
    private Integer gridCols;
    private String facilities;
    /** 1 空闲、2 使用中、3 检修中 */
    private Integer status;

    /** 状态中文名，前端直接显示（只有管理员能改） */
    private String statusName;

    /** 只有状态 1（空闲）才能被安排讲座 */
    private Boolean selectable;

    /** 已绑定到该场地的讲座数（只在管理页需要，列表查询时填充） */
    private Long lectureCount;

    private LocalDateTime createTime;

    public static VenueVO of(Venue venue) {
        VenueVO vo = new VenueVO();
        vo.setId(venue.getId());
        vo.setName(venue.getName());
        vo.setBuilding(venue.getBuilding());
        vo.setFloor(venue.getFloor());
        vo.setRoomNo(venue.getRoomNo());
        vo.setLocationDesc(venue.getLocationDesc());
        vo.setType(venue.getType());
        vo.setTypeName(typeName(venue.getType()));
        vo.setCapacity(venue.getCapacity());
        vo.setGridRows(venue.getGridRows());
        vo.setGridCols(venue.getGridCols());
        vo.setFacilities(venue.getFacilities());
        vo.setStatus(venue.getStatus());
        vo.setStatusName(statusName(venue.getStatus()));
        vo.setSelectable(venue.getStatus() != null && venue.getStatus() == 1);
        vo.setCreateTime(venue.getCreateTime());
        return vo;
    }

    /** 场地状态中文名：1 空闲、2 使用中、3 检修中 */
    public static String statusName(Integer status) {
        if (status == null) {
            return "未知";
        }
        return switch (status) {
            case 1 -> "空闲可用";
            case 2 -> "使用中";
            case 3 -> "检修中";
            default -> "未知";
        };
    }

    public static String typeName(Integer type) {
        if (type == null) {
            return "未知";
        }
        return switch (type) {
            case 1 -> "教室";
            case 2 -> "讲堂";
            case 3 -> "报告厅";
            default -> "其他";
        };
    }
}
