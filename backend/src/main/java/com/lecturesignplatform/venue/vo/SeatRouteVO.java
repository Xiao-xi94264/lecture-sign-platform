package com.lecturesignplatform.venue.vo;

import lombok.Data;

import java.util.List;

/**
 * 单人进出场路线。
 *
 * <p><b>为什么不能只存一张"场地路线图"：</b>入口到讲台只有一条路，但
 * 「A 区 3 排 5 列」和「C 区 18 排 25 列」的走法完全不同——一个刚进门就到，
 * 一个要穿过整条过道。所以路线不存表，而是按座位的行列实时算：
 * 入口按座位靠哪一侧选最近的侧门，出场走对面的过道，形成单向人流。</p>
 *
 * <p>坐标沿用场地示意画布的 0~100 归一化体系，前端 SVG 直接画折线。</p>
 */
@Data
public class SeatRouteVO {

    private String seatNo;

    /** 如 A区3排5列 */
    private String positionDesc;

    private String zone;
    private Integer rowNo;
    private Integer colNo;

    /** 入场路线（兼容旧字段，等同 routes 中的 ENTRY） */
    private RouteLine entry;

    /** 出场路线（兼容旧字段，等同 routes 中的 EXIT） */
    private RouteLine exit;

    /**
     * 按该座位实时算出的全部路线：入场入座 / 退场 / 紧急疏散 / 洗手间。
     * 每条路线的两端固定为「所选座位」与「一扇门」，中途只走过道/排间空隙，不跨过其他座位。
     */
    private List<RouteLine> routes;

    /** 一条折线 + 一句人话指引 */
    @Data
    public static class RouteLine {

        /** ENTRY / EXIT / EMERGENCY / TOILET */
        private String routeType;

        /** 入场入座路线 / 退场路线 / 紧急疏散路线 / 洗手间路线 */
        private String name;

        /** 走哪个门：西门 / 东门 / 正门 */
        private String doorName;

        /** 文字指引，不看图也能走 */
        private String direction;

        private String color;

        /** 估算步行距离（米），按画布 100 单位 ≈ 30 米换算 */
        private double distanceMeters;

        private List<Point> points;
    }

    @Data
    public static class Point {

        private double x;
        private double y;

        public Point() {
        }

        public Point(double x, double y) {
            this.x = x;
            this.y = y;
        }
    }
}