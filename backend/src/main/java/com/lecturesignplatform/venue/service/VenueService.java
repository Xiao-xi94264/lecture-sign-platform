package com.lecturesignplatform.venue.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.lecturesignplatform.common.context.UserContext;
import com.lecturesignplatform.common.enums.Role;
import com.lecturesignplatform.common.enums.RegistrationStatus;
import com.lecturesignplatform.common.exception.BizException;
import com.lecturesignplatform.common.result.ResultCode;
import com.lecturesignplatform.lecture.entity.Lecture;
import com.lecturesignplatform.lecture.mapper.LectureMapper;
import com.lecturesignplatform.registration.entity.Registration;
import com.lecturesignplatform.registration.mapper.RegistrationMapper;
import com.lecturesignplatform.venue.dto.VenueSaveDTO;
import com.lecturesignplatform.venue.entity.Venue;
import com.lecturesignplatform.venue.entity.VenueRoute;
import com.lecturesignplatform.venue.entity.VenueSeat;
import com.lecturesignplatform.venue.mapper.VenueMapper;
import com.lecturesignplatform.venue.mapper.VenueRouteMapper;
import com.lecturesignplatform.venue.mapper.VenueSeatMapper;
import com.lecturesignplatform.venue.vo.SeatMapVO;
import com.lecturesignplatform.venue.vo.SeatRouteVO;
import com.lecturesignplatform.venue.vo.VenueRouteVO;
import com.lecturesignplatform.venue.vo.VenueVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 场地业务：场地增删改查、座位图、路线、讲座与场地的绑定。
 *
 * <p><b>座位为什么是懒生成的？</b>一间 200 人的讲堂 seed 里要写 200 行 INSERT，
 * 三个人合并时这份 SQL 必然冲突。改成第一次打开座位图时按
 * {@code grid_rows × grid_cols} 自动生成，一条 SQL 都不用写。
 * {@link #ensureSeats} 幂等：已存在直接返回。</p>
 *
 * <p><b>权限口径：</b>查询对三种角色开放（学生也要看场地和路线），
 * 新增/修改/绑定讲座仅主办方与管理员，停用/删除仅管理员。</p>
 *
 * @author lhg（本次新增：场地 / 座位 / 路线）
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VenueService {

    // ---- 路线示意图的坐标常量（0~100 画布，y 向下，讲台在上方）----
    /** 座位区左边界 / 宽度 */
    private static final double SEAT_LEFT = 24;
    private static final double SEAT_WIDTH = 52;
    /** 座位区上边界（讲台下方留出的过道）/ 高度 */
    private static final double SEAT_TOP = 30;
    private static final double SEAT_HEIGHT = 52;
    /** 左右两条纵向过道的 x 坐标 */
    private static final double AISLE_LEFT = 20;
    private static final double AISLE_RIGHT = 80;
    /** 侧门开在左右墙上，y 坐标；门宽 6 */
    private static final double DOOR_WEST_X = 6;
    private static final double DOOR_EAST_X = 94;
    private static final double DOOR_SIDE_Y = 70;
    /** 正门开在后墙中间（y=92 是墙），出场点落到墙外一点 */
    private static final double DOOR_MAIN_Y = 92;
    /** 后排横向通道 */
    private static final double BACK_CORRIDOR_Y = 86;

    private final VenueMapper venueMapper;
    private final VenueSeatMapper venueSeatMapper;
    private final VenueRouteMapper venueRouteMapper;
    private final LectureMapper lectureMapper;
    private final RegistrationMapper registrationMapper;

    // ==================================================================
    // 一、场地查询与管理
    // ==================================================================

    /**
     * 场地列表：按容量区间与类型筛选，供主办方"挑一间装得下的教室"。
     *
     * <p><b>状态过滤按角色切：</b>管理员要看全部（否则检修中的房间在管理页消失，
     * 没法改回空闲）；主办方只看 status=1 空闲，因为 2 使用中 / 3 检修中的房间
     * 排讲座会被 {@link #bindLecture} 拒掉，摆在他面前只会导致"点了却报错"。</p>
     */
    public List<VenueVO> list(String keyword, Integer type, Integer minCapacity, Integer maxCapacity) {
        LambdaQueryWrapper<Venue> wrapper = Wrappers.<Venue>lambdaQuery()
                .orderByAsc(Venue::getCapacity);
        if (UserContext.isAdmin()) {
            // 管理员看三种状态，按"空闲 → 使用中 → 检修中"排，便于批量改状态
            wrapper.orderByAsc(Venue::getStatus);
        } else {
            wrapper.eq(Venue::getStatus, 1);
        }
        if (StringUtils.hasText(keyword)) {
            wrapper.and(w -> w.like(Venue::getName, keyword)
                    .or().like(Venue::getBuilding, keyword)
                    .or().like(Venue::getRoomNo, keyword));
        }
        if (type != null) {
            wrapper.eq(Venue::getType, type);
        }
        if (minCapacity != null) {
            wrapper.ge(Venue::getCapacity, minCapacity);
        }
        if (maxCapacity != null) {
            wrapper.le(Venue::getCapacity, maxCapacity);
        }

        List<Venue> venues = venueMapper.selectList(wrapper);
        List<VenueVO> result = new ArrayList<>(venues.size());
        for (Venue venue : venues) {
            VenueVO vo = VenueVO.of(venue);
            vo.setLectureCount(lectureMapper.selectCount(
                    Wrappers.<Lecture>lambdaQuery().eq(Lecture::getVenueId, venue.getId())));
            result.add(vo);
        }
        return result;
    }

    public VenueVO detail(Long id) {
        return VenueVO.of(requireVenue(id));
    }

    @Transactional(rollbackFor = Exception.class)
    public VenueVO create(VenueSaveDTO dto) {
        requireManager();
        Venue venue = new Venue();
        apply(venue, dto);
        venue.setStatus(1);
        venueMapper.insert(venue);
        // 建完立刻铺座位，前端打开座位图时不用再等一次懒生成
        ensureSeats(venue);
        return VenueVO.of(venue);
    }

    @Transactional(rollbackFor = Exception.class)
    public VenueVO update(Long id, VenueSaveDTO dto) {
        requireManager();
        Venue venue = requireVenue(id);
        // 网格没传表示"不改"，传了才比对；只有真的变了才重建座位
        boolean gridChanged = (dto.getGridRows() != null && !dto.getGridRows().equals(venue.getGridRows()))
                || (dto.getGridCols() != null && !dto.getGridCols().equals(venue.getGridCols()));
        apply(venue, dto);
        venueMapper.updateById(venue);
        if (gridChanged) {
            // 网格变了旧座位号就对不上，整批重建；已占座位保留原号（可能有越界，前端会标为"已占但不在图内"）
            long occupied = registrationMapper.selectCount(Wrappers.<Registration>lambdaQuery()
                    .isNotNull(Registration::getSeatNo)
                    .inSql(Registration::getLectureId,
                            "select id from lecture where venue_id = " + id));
            if (occupied > 0) {
                throw new BizException(ResultCode.PARAM_ERROR, "该场地已有 " + occupied + " 个座位被占用，不能修改座位网格");
            }
            venueSeatMapper.delete(Wrappers.<VenueSeat>lambdaQuery().eq(VenueSeat::getVenueId, id));
            ensureSeats(venue);
        }
        return VenueVO.of(venue);
    }

    /**
     * 改场地状态，仅管理员：1 空闲、2 使用中、3 检修中。
     *
     * <p>主办方没有这个入口——"这间教室今天能不能用"属于教务/场馆管理的判断，
     * 让每个主办方都能把房间标成检修，排课就没人说得清了。</p>
     */
    public void changeStatus(Long id, Integer status) {
        if (!UserContext.isAdmin()) {
            throw new BizException(ResultCode.FORBIDDEN, "仅管理员可修改教室状态");
        }
        if (status == null || (status != 1 && status != 2 && status != 3)) {
            throw new BizException(ResultCode.PARAM_ERROR, "教室状态只能是 1 空闲、2 使用中、3 检修中");
        }
        Venue venue = requireVenue(id);
        venue.setStatus(status);
        venueMapper.updateById(venue);
        log.info("管理员把场地 {} 的状态改为 {}", venue.getName(), VenueVO.statusName(status));
    }

    /** 逻辑删除，仅管理员；已绑定讲座的场地不允许删 */
    public void delete(Long id) {
        if (!UserContext.isAdmin()) {
            throw new BizException(ResultCode.FORBIDDEN, "仅管理员可删除场地");
        }
        long bound = lectureMapper.selectCount(Wrappers.<Lecture>lambdaQuery().eq(Lecture::getVenueId, id));
        if (bound > 0) {
            throw new BizException(ResultCode.PARAM_ERROR, "该场地仍被 " + bound + " 场讲座使用，不能删除");
        }
        venueMapper.deleteById(id);
    }

    // ==================================================================
    // 二、座位图
    // ==================================================================

    /**
     * 场地座位图（不带讲座上下文，管理端预览用）。
     */
    public SeatMapVO seatMap(Long venueId) {
        return buildSeatMap(requireVenue(venueId), null, null);
    }

    /**
     * 场地座位图 + 指定讲座的占座情况。
     *
     * <p>管理员在场地管理里"查看座位"走这个重载：能看到某一场讲座哪些座位已被选，
     * 但他没有报名单，所以不会出现 MINE，永远是只读图。</p>
     */
    public SeatMapVO seatMap(Long venueId, Long lectureId) {
        return buildSeatMap(requireVenue(venueId), lectureId, UserContext.currentUserId());
    }

    /**
     * 懒生成座位。幂等：已有座位直接返回，不做任何写入。
     *
     * <p>座位号规则：行用字母（A、B、C…），列用数字，拼接成 A1 / B12。
     * 区域按行号三等分：前 1/3 前区、中 1/3 中区、后 1/3 后区。</p>
     */
    public List<VenueSeat> ensureSeats(Venue venue) {
        List<VenueSeat> exist = venueSeatMapper.selectList(Wrappers.<VenueSeat>lambdaQuery()
                .eq(VenueSeat::getVenueId, venue.getId())
                .orderByAsc(VenueSeat::getRowNo).orderByAsc(VenueSeat::getColNo));
        if (!exist.isEmpty()) {
            return exist;
        }

        int rows = venue.getGridRows() == null ? 0 : venue.getGridRows();
        int cols = venue.getGridCols() == null ? 0 : venue.getGridCols();
        List<VenueSeat> created = new ArrayList<>(rows * cols);
        for (int r = 1; r <= rows; r++) {
            for (int c = 1; c <= cols; c++) {
                VenueSeat seat = new VenueSeat();
                seat.setVenueId(venue.getId());
                seat.setSeatNo(rowLetter(r) + c);
                seat.setRowNo(r);
                seat.setColNo(c);
                String zone = zoneOf(r, rows);
                seat.setZone(zone);
                // 口语化坐标：学生看座位号 A1 分不清在第几排第几列，多存一列给人看
                seat.setPositionDesc(zone + "区" + r + "排" + c + "列");
                // 每行首尾两列算"靠过道"，方便学生挑起身不打扰别人的位置
                seat.setSeatType(c == 1 || c == cols ? 2 : 1);
                seat.setStatus(1);
                venueSeatMapper.insert(seat);
                created.add(seat);
            }
        }
        log.info("场地 {} 首次打开座位图，生成 {} 个座位（{} 行 × {} 列）",
                venue.getName(), created.size(), rows, cols);
        return created;
    }

    /**
     * 组装座位图。{@code lectureId} 与 {@code userId} 同时给出时，
     * 会把该用户在这场的座位标成 MINE。
     */
    public SeatMapVO buildSeatMap(Venue venue, Long lectureId, Long userId) {
        List<VenueSeat> seats = ensureSeats(venue);

        Set<String> occupied = new HashSet<>();
        String mySeat = null;
        String myType = null;
        if (lectureId != null) {
            // 只算"还占着座位"的报名：已取消 / 候补 / 未到场不该让座位显示成已被选，
            // 否则取消报名的人会一直堵着一个座位，别人永远选不了。
            List<Registration> regs = registrationMapper.selectList(Wrappers.<Registration>lambdaQuery()
                    .eq(Registration::getLectureId, lectureId)
                    .isNotNull(Registration::getSeatNo)
                    .in(Registration::getStatus,
                            RegistrationStatus.REGISTERED,
                            RegistrationStatus.CHECKED_IN,
                            RegistrationStatus.ATTENDED,
                            RegistrationStatus.EVALUATED));
            for (Registration reg : regs) {
                occupied.add(reg.getSeatNo());
                if (userId != null && userId.equals(reg.getUserId())) {
                    mySeat = reg.getSeatNo();
                    myType = reg.getSeatAssignType();
                }
            }
        }

        SeatMapVO vo = new SeatMapVO();
        vo.setVenueId(venue.getId());
        vo.setVenueName(venue.getName());
        vo.setVenueTypeName(VenueVO.typeName(venue.getType()));
        vo.setCapacity(venue.getCapacity());
        vo.setRows(venue.getGridRows());
        vo.setCols(venue.getGridCols());
        vo.setMySeatNo(mySeat);
        vo.setMySeatAssignType(myType);

        List<SeatMapVO.SeatVO> seatVOs = new ArrayList<>(seats.size());
        long available = 0;
        for (VenueSeat seat : seats) {
            String state;
            if (seat.getStatus() != null && seat.getStatus() == 0) {
                state = "DISABLED";
            } else if (mySeat != null && mySeat.equals(seat.getSeatNo())) {
                state = "MINE";
            } else if (occupied.contains(seat.getSeatNo())) {
                state = "OCCUPIED";
            } else {
                state = "AVAILABLE";
                available++;
            }
            seatVOs.add(SeatMapVO.SeatVO.of(seat, state));
        }
        seatVOs.sort(Comparator.comparing(SeatMapVO.SeatVO::getRowNo).thenComparing(SeatMapVO.SeatVO::getColNo));
        vo.setSeats(seatVOs);
        vo.setOccupiedCount(occupied.size());
        vo.setAvailableCount(available);
        // 顺手把"我的座位"翻译成 A区12排13列，前端不用自己拼字符串
        final String mineSeatNo = mySeat;
        if (mineSeatNo != null) {
            seatVOs.stream()
                    .filter(s -> mineSeatNo.equals(s.getSeatNo()))
                    .findFirst()
                    .ifPresent(s -> vo.setMySeatPosition(s.getPositionDesc()));
        }
        return vo;
    }

    // ==================================================================
    // 三、路线
    // ==================================================================

    /** 路线列表，可按类型过滤；不传类型返回该场地全部路线，按类型和 sort 排序 */
    public List<VenueRouteVO> routes(Long venueId, String routeType) {
        requireVenue(venueId);
        LambdaQueryWrapper<VenueRoute> wrapper = Wrappers.<VenueRoute>lambdaQuery()
                .eq(VenueRoute::getVenueId, venueId)
                .eq(VenueRoute::getStatus, 1)
                .orderByAsc(VenueRoute::getRouteType)
                .orderByAsc(VenueRoute::getSort);
        if (StringUtils.hasText(routeType)) {
            wrapper.eq(VenueRoute::getRouteType, routeType);
        }
        return venueRouteMapper.selectList(wrapper).stream().map(VenueRouteVO::of).toList();
    }

    /** 按讲座查它所在场地的全部路线（学生从讲座详情直接进路线页用） */
    public Map<String, Object> routesOfLecture(Long lectureId) {
        Lecture lecture = lectureMapper.selectById(lectureId);
        if (lecture == null) {
            throw new BizException(ResultCode.NOT_FOUND, "讲座不存在");
        }
        Map<String, Object> result = new HashMap<>();
        if (lecture.getVenueId() == null) {
            result.put("venue", null);
            result.put("routes", List.of());
            return result;
        }
        Venue venue = requireVenue(lecture.getVenueId());
        result.put("venue", VenueVO.of(venue));
        result.put("routes", routes(venue.getId(), null));
        return result;
    }

    // ==================================================================
    // 三之二、单人进出场路线（按座位实时算）
    // ==================================================================

    /**
     * 某个座位专属的入场 / 出场路线。
     *
     * <p><b>为什么不是查表：</b>一张场地路线图只能画"大门在哪"，画不出
     * 「A 区 3 排 5 列」和「C 区 18 排 25 列」的差别。这里按座位行列现算。</p>
     *
     * <p><b>坐标（与前端 SVG 完全同一套 0~100 画布，y 向下）：</b></p>
     * <ul>
     *   <li>房间 6~94 × 8~92，讲台在<b>最上面</b>（y 12~21），观众席在讲台下方；</li>
     *   <li>座位区 x 24~76、y 30~82，座位中心按行列等分；</li>
     *   <li>西门 (6,70)、东门 (94,70) 开在左右墙上，正门 (50,92) 开在后墙中间；</li>
     *   <li>左右过道 x=20 / x=80，后排横向通道 y=86。</li>
     * </ul>
     *
     * <p><b>规则（每个座位都不一样）：</b>入场只走自己这半边的侧门和过道；
     * 出场走对侧过道，前中区的座位从对侧侧门走，后 1/3 的座位直接走正门——
     * 进出方向相反，散场不会在过道里对撞。</p>
     */
    public SeatRouteVO seatRoute(Long lectureId, String seatNo) {
        Lecture lecture = lectureMapper.selectById(lectureId);
        if (lecture == null) {
            throw new BizException(ResultCode.LECTURE_NOT_FOUND);
        }
        if (lecture.getVenueId() == null) {
            throw new BizException(ResultCode.PARAM_ERROR, "这场讲座还没有安排场地，暂无路线");
        }
        Venue venue = requireVenue(lecture.getVenueId());
        List<VenueSeat> seats = ensureSeats(venue);

        String normalized = seatNo == null ? "" : seatNo.trim().toUpperCase();
        VenueSeat seat = seats.stream()
                .filter(s -> s.getSeatNo().equalsIgnoreCase(normalized))
                .findFirst()
                .orElseThrow(() -> new BizException(ResultCode.PARAM_ERROR,
                        "座位 " + normalized + " 不在「" + venue.getName() + "」的座位图里"));

        int rows = venue.getGridRows() == null || venue.getGridRows() <= 0 ? 1 : venue.getGridRows();
        int cols = venue.getGridCols() == null || venue.getGridCols() <= 0 ? 1 : venue.getGridCols();

        // 座位中心点：座位区分成 rows × cols 个格子，取格子中心
        double seatX = SEAT_LEFT + (seat.getColNo() - 0.5) * (SEAT_WIDTH / cols);
        double rowH = SEAT_HEIGHT / rows;
        double seatY = SEAT_TOP + (seat.getRowNo() - 0.5) * rowH;
        // 本排前排的空隙：人是从"本排前面那道缝"横向走到过道，而不是从座位里穿过去
        double gapY = SEAT_TOP + (seat.getRowNo() - 1) * rowH;

        // 入场：左半边走西门+左过道，右半边走东门+右过道
        boolean leftSide = seat.getColNo() <= cols / 2.0;
        double inAisle = leftSide ? AISLE_LEFT : AISLE_RIGHT;
        double outAisle = leftSide ? AISLE_RIGHT : AISLE_LEFT;
        double inDoorX = leftSide ? DOOR_WEST_X : DOOR_EAST_X;
        String inDoorName = leftSide ? "西门" : "东门";
        // 后 1/3 的座位散场直接走正门：离后墙最近，不用横穿整间教室
        boolean backThird = seat.getRowNo() > rows * 2.0 / 3.0;
        String outDoorName = backThird ? "正门" : (leftSide ? "东门" : "西门");

        String zoneName = seat.getZone() == null ? "中" : seat.getZone();
        String zoneText = zoneName + "区";

        SeatRouteVO vo = new SeatRouteVO();
        vo.setSeatNo(seat.getSeatNo());
        vo.setPositionDesc(seat.getPositionDesc() != null
                ? seat.getPositionDesc()
                : zoneText + seat.getRowNo() + "排" + seat.getColNo() + "列");
        vo.setZone(zoneName);
        vo.setRowNo(seat.getRowNo());
        vo.setColNo(seat.getColNo());

        // 入场：侧门 → 本侧过道 → 走到自己那一排前面的缝 → 横移到自己的列 → 后撤一步入座
        List<SeatRouteVO.Point> entryPoints = List.of(
                new SeatRouteVO.Point(inDoorX, DOOR_SIDE_Y),
                new SeatRouteVO.Point(inAisle, DOOR_SIDE_Y),
                new SeatRouteVO.Point(inAisle, gapY),
                new SeatRouteVO.Point(seatX, gapY),
                new SeatRouteVO.Point(seatX, seatY));
        SeatRouteVO.RouteLine entry = new SeatRouteVO.RouteLine();
        entry.setName("入场路线");
        entry.setDoorName(inDoorName);
        entry.setColor("#409EFF");
        entry.setPoints(entryPoints);
        entry.setDistanceMeters(round1(length(entryPoints) * 0.3));
        entry.setDirection(String.format("从%s进入 → 沿%s侧过道走到第 %d 排 → 第 %d 列入座（%s）",
                inDoorName, leftSide ? "左" : "右", seat.getRowNo(), seat.getColNo(),
                vo.getPositionDesc()));

        // 出场：先横移到对侧过道，再按"后 1/3 走正门 / 其余走对侧门"离场
        List<SeatRouteVO.Point> exitPoints;
        if (backThird) {
            exitPoints = List.of(
                    new SeatRouteVO.Point(seatX, seatY),
                    new SeatRouteVO.Point(seatX, gapY),
                    new SeatRouteVO.Point(outAisle, gapY),
                    new SeatRouteVO.Point(outAisle, BACK_CORRIDOR_Y),
                    new SeatRouteVO.Point(50, BACK_CORRIDOR_Y),
                    new SeatRouteVO.Point(50, DOOR_MAIN_Y));
        } else {
            exitPoints = List.of(
                    new SeatRouteVO.Point(seatX, seatY),
                    new SeatRouteVO.Point(seatX, gapY),
                    new SeatRouteVO.Point(outAisle, gapY),
                    new SeatRouteVO.Point(outAisle, DOOR_SIDE_Y),
                    new SeatRouteVO.Point(leftSide ? DOOR_EAST_X : DOOR_WEST_X, DOOR_SIDE_Y));
        }
        SeatRouteVO.RouteLine exit = new SeatRouteVO.RouteLine();
        exit.setName("出场路线");
        exit.setDoorName(outDoorName);
        exit.setColor("#67C23A");
        exit.setPoints(exitPoints);
        exit.setDistanceMeters(round1(length(exitPoints) * 0.3));
        exit.setDirection(String.format("散场后从%s起身 → 沿%s侧过道%s → 从%s离场（和入场方向相反，不会对撞）",
                vo.getPositionDesc(), leftSide ? "右" : "左",
                backThird ? "向后走到后墙" : "向侧门走", outDoorName));

        vo.setEntry(entry);
        vo.setExit(exit);
        return vo;
    }

    /** 折线总长度（画布单位） */
    private double length(List<SeatRouteVO.Point> points) {
        double total = 0;
        for (int i = 1; i < points.size(); i++) {
            double dx = points.get(i).getX() - points.get(i - 1).getX();
            double dy = points.get(i).getY() - points.get(i - 1).getY();
            total += Math.sqrt(dx * dx + dy * dy);
        }
        return total;
    }

    private double round1(double value) {
        return Math.round(value * 10) / 10.0;
    }

    // ==================================================================
    // 四、讲座 ↔ 场地绑定
    // ==================================================================

    /**
     * 给讲座挑场地。主办方只能改自己的讲座，管理员不限。
     *
     * <p>容量校验：场地容量小于讲座名额时拒绝——否则会出现"报名成功但没座位"，
     * 这比选不到场地更难解释。讲座 capacity 为 0 表示不限名额，此时直接放行。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public VenueVO bindLecture(Long lectureId, Long venueId) {
        requireManager();
        Lecture lecture = lectureMapper.selectById(lectureId);
        if (lecture == null) {
            throw new BizException(ResultCode.LECTURE_NOT_FOUND);
        }
        if (!UserContext.isAdmin() && !UserContext.getRequired().id().equals(lecture.getOrganizerId())) {
            throw new BizException(ResultCode.FORBIDDEN, "只能给自己发布的讲座安排场地");
        }
        Venue venue = requireVenue(venueId);
        // 老师（主办方）只能选"空闲"的教室：使用中会被别的课占着，检修中根本不能用
        if (venue.getStatus() == null || venue.getStatus() != 1) {
            throw new BizException(ResultCode.PARAM_ERROR,
                    "「" + venue.getName() + "」当前状态是" + VenueVO.statusName(venue.getStatus())
                            + "，只能选择空闲可用的教室");
        }
        int capacity = lecture.getCapacity() == null ? 0 : lecture.getCapacity();
        if (capacity > 0 && capacity > venue.getCapacity()) {
            throw new BizException(ResultCode.PARAM_ERROR,
                    "场地容量 " + venue.getCapacity() + " 人，小于讲座名额 " + capacity + " 人，请换更大的场地");
        }
        if (capacity > 0 && capacity > venue.getGridRows() * venue.getGridCols()) {
            throw new BizException(ResultCode.PARAM_ERROR,
                    "该场地可选的座位只有 " + (venue.getGridRows() * venue.getGridCols()) + " 个，小于讲座名额");
        }

        lectureMapper.update(null, Wrappers.<Lecture>lambdaUpdate()
                .eq(Lecture::getId, lectureId)
                .set(Lecture::getVenueId, venueId)
                .set(Lecture::getLocation, venue.getName()));
        // 换了场地，原有的座位号全部失效，统一清空，让学生重新选
        registrationMapper.update(null, Wrappers.<Registration>lambdaUpdate()
                .eq(Registration::getLectureId, lectureId)
                .set(Registration::getSeatNo, null)
                .set(Registration::getSeatAssignType, null));
        return VenueVO.of(venue);
    }

    /** 讲座已绑定的场地，未绑定返回 null（前端据此提示"主办方尚未安排场地"） */
    public VenueVO venueOfLecture(Long lectureId) {
        Lecture lecture = lectureMapper.selectById(lectureId);
        if (lecture == null) {
            throw new BizException(ResultCode.NOT_FOUND, "讲座不存在");
        }
        if (lecture.getVenueId() == null) {
            return null;
        }
        Venue venue = venueMapper.selectById(lecture.getVenueId());
        return venue == null ? null : VenueVO.of(venue);
    }

    // ==================================================================
    // 内部工具
    // ==================================================================

    public Venue requireVenue(Long id) {
        Venue venue = venueMapper.selectById(id);
        if (venue == null) {
            throw new BizException(ResultCode.NOT_FOUND, "场地不存在：" + id);
        }
        return venue;
    }

    private void requireManager() {
        int role = UserContext.currentRoleCode();
        if (role != Role.ADMIN.getCode() && role != Role.ORGANIZER.getCode()) {
            throw new BizException(ResultCode.FORBIDDEN, "仅主办方或管理员可维护场地");
        }
    }

    private void apply(Venue venue, VenueSaveDTO dto) {
        venue.setName(dto.getName().trim());
        venue.setBuilding(dto.getBuilding().trim());
        venue.setFloor(dto.getFloor());
        venue.setRoomNo(dto.getRoomNo().trim());
        venue.setLocationDesc(dto.getLocationDesc() == null ? null : dto.getLocationDesc().trim());
        venue.setType(dto.getType());
        venue.setCapacity(dto.getCapacity());
        // 网格优先用调用方传的；没传就沿用已有值；新增时按容量推算（默认 10 列，行数向上取整）
        if (dto.getGridCols() != null) {
            venue.setGridCols(dto.getGridCols());
        } else if (venue.getGridCols() == null) {
            venue.setGridCols(Math.min(10, dto.getCapacity()));
        }
        if (dto.getGridRows() != null) {
            venue.setGridRows(dto.getGridRows());
        } else if (venue.getGridRows() == null) {
            venue.setGridRows(Math.max(1, (int) Math.ceil(dto.getCapacity() / (double) venue.getGridCols())));
        }
        venue.setFacilities(dto.getFacilities());
    }

    /** 1→A、2→B…超过 26 行用 AA/AB 兜底 */
    private String rowLetter(int row) {
        if (row <= 26) {
            return String.valueOf((char) ('A' + row - 1));
        }
        int first = (row - 1) / 26;
        int second = (row - 1) % 26;
        return String.valueOf((char) ('A' + first - 1)) + (char) ('A' + second);
    }

    /**
     * 区域按行号三等分：前 1/3 为 A 区、中 1/3 为 B 区、后 1/3 为 C 区。
     *
     * <p>返回字母而不是"前区/中区"是为了和 {@code position_desc} 的口径统一：
     * A区12排13列，学生能直接照着找。</p>
     */
    private String zoneOf(int row, int rows) {
        if (rows <= 3) {
            if (row == 1) return "A";
            return row == rows ? "C" : "B";
        }
        double ratio = row / (double) rows;
        if (ratio <= 1.0 / 3) {
            return "A";
        }
        return ratio <= 2.0 / 3 ? "B" : "C";
    }
}
