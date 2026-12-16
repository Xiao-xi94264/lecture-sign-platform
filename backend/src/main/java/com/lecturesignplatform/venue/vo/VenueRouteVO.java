package com.lecturesignplatform.venue.vo;

import com.lecturesignplatform.venue.entity.VenueRoute;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 路线视图对象。
 *
 * <p>{@link #points} 是把库里的 {@code path_json}（"10,96;10,84;28,66"）解析成
 * 结构化坐标后给前端的。解析放在后端的好处：前端 SVG 里直接 {@code v-for} 绑点，
 * 不用在三个页面各写一遍字符串切分。</p>
 */
@Data
public class VenueRouteVO {

    private Long id;
    private Long venueId;
    private String routeType;
    private String routeTypeName;
    private String name;
    private String direction;
    private String color;
    private Integer sort;

    /** 折线点位，元素是 {x, y}，画布 0~100 */
    private List<Point> points = new ArrayList<>();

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

    public static VenueRouteVO of(VenueRoute route) {
        VenueRouteVO vo = new VenueRouteVO();
        vo.setId(route.getId());
        vo.setVenueId(route.getVenueId());
        vo.setRouteType(route.getRouteType());
        vo.setRouteTypeName(typeName(route.getRouteType()));
        vo.setName(route.getName());
        vo.setDirection(route.getDirection());
        vo.setColor(route.getColor());
        vo.setSort(route.getSort());
        vo.setPoints(parsePath(route.getPathJson()));
        return vo;
    }

    /** "10,96;10,84;28,66" → [{10,96},{10,84},{28,66}]，脏数据不抛异常，跳过即可 */
    public static List<Point> parsePath(String pathJson) {
        List<Point> points = new ArrayList<>();
        if (pathJson == null || pathJson.isBlank()) {
            return points;
        }
        for (String segment : pathJson.split(";")) {
            String[] xy = segment.split(",");
            if (xy.length != 2) {
                continue;
            }
            try {
                points.add(new Point(Double.parseDouble(xy[0].trim()), Double.parseDouble(xy[1].trim())));
            } catch (NumberFormatException ignored) {
                // 单条脏点跳过，不影响整条路线
            }
        }
        return points;
    }

    public static String typeName(String type) {
        if (type == null) {
            return "路线";
        }
        return switch (type) {
            case "ENTRY" -> "入场路线";
            case "SEAT" -> "入座引导";
            case "EXIT" -> "退场路线";
            case "EMERGENCY" -> "紧急疏散";
            case "TOILET" -> "洗手间路线";
            default -> "其他路线";
        };
    }
}
