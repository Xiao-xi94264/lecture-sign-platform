package com.lecturesignplatform.venue.vo;

import com.lecturesignplatform.venue.entity.VenueSeat;
import lombok.Data;

import java.util.List;

/**
 * 座位图。
 *
 * <p>前端拿到这个结构就能直接画格子：{@code rows × cols} 的二维表，
 * 每个格子根据 {@link SeatVO#getState()} 上色（可选 / 已占 / 我的 / 停用）。
 * 状态由后端算好，前端不再自己推断——否则"我的座位"和"已占"两份判断逻辑迟早会不一致。</p>
 */
@Data
public class SeatMapVO {

    private Long venueId;
    private String venueName;
    private String venueTypeName;
    private Integer capacity;
    private Integer rows;
    private Integer cols;

    /** 已占座位数 */
    private long occupiedCount;

    /** 可选座位数 */
    private long availableCount;

    /** 当前登录人在本场讲座的座位，未选座为 null */
    private String mySeatNo;

    /** 当前登录人座位来源：SELF / RANDOM */
    private String mySeatAssignType;

    /** 当前登录人座位的位置描述，如 A区12排13列 */
    private String mySeatPosition;

    /** 全部座位 */
    private List<SeatVO> seats;

    /**
     * 单个座位。
     *
     * <p>{@code state} 取值：{@code AVAILABLE} 可选、{@code OCCUPIED} 已被他人选、
     * {@code MINE} 我的座位、{@code DISABLED} 停用。前端只认这四个值。</p>
     */
    @Data
    public static class SeatVO {

        private String seatNo;
        private Integer rowNo;
        private Integer colNo;
        private String zone;
        private Integer seatType;

        /** 位置描述，如 A区12排13列；老数据没有这一列时按 zone/row/col 现算 */
        private String positionDesc;

        /** AVAILABLE / OCCUPIED / MINE / DISABLED */
        private String state;

        /** 状态中文名：可选 / 已被选 / 我的座位 / 停用，前端图例与提示直接用它 */
        private String stateName;

        public static SeatVO of(VenueSeat seat, String state) {
            SeatVO vo = new SeatVO();
            vo.setSeatNo(seat.getSeatNo());
            vo.setRowNo(seat.getRowNo());
            vo.setColNo(seat.getColNo());
            vo.setZone(seat.getZone());
            vo.setSeatType(seat.getSeatType());
            vo.setPositionDesc(seat.getPositionDesc() != null
                    ? seat.getPositionDesc()
                    : seat.getZone() + "区" + seat.getRowNo() + "排" + seat.getColNo() + "列");
            vo.setState(state);
            vo.setStateName(stateName(state));
            return vo;
        }

        public static String stateName(String state) {
            return switch (state) {
                case "AVAILABLE" -> "可选";
                case "OCCUPIED" -> "已被选";
                case "MINE" -> "我的座位";
                case "DISABLED" -> "停用";
                default -> state;
            };
        }
    }
}
