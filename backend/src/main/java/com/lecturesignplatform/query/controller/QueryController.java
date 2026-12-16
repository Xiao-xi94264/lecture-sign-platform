package com.lecturesignplatform.query.controller;

import com.lecturesignplatform.common.context.UserContext;
import com.lecturesignplatform.common.enums.Role;
import com.lecturesignplatform.common.exception.BizException;
import com.lecturesignplatform.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 按"人"检索数据：学号 → 参加过哪些讲座；工号 → 举办过哪些讲座。
 *
 * <p>为什么单独做一个模块：原来的查询都是"按讲座查人"（某场讲座的报名名单），
 * 而实际使用中最常见的两个问法是反过来的——辅导员问"这个学生这一年到底去了哪几场"，
 * 教务问"这位老师开了几场、到场率多少"。这两个查询跨越 registration / lecture /
 * checkin_record 三张表，用 MyBatis-Plus 的 lambda 拼起来反而更绕，直接走
 * JdbcTemplate 的只读 SQL 更直观，也不需要为报表专门建视图。</p>
 *
 * <p>权限：只有主办方（2）与管理员（3）能查别人的数据；学生只能看自己的报名
 * （走 {@code /registrations/mine}），这里直接拒绝。</p>
 */
@Slf4j
@Tag(name = "按人检索", description = "按学号查参加的讲座、按工号查举办的讲座")
@RestController
@RequestMapping("/query")
@RequiredArgsConstructor
public class QueryController {

    private final JdbcTemplate jdbcTemplate;

    /** 分页上限，防止前端传 pageSize=99999 把整个库拉出来 */
    private static final int MAX_PAGE_SIZE = 100;

    private void requireStaff() {
        Integer role = UserContext.currentRoleCode();
        if (role == null || (role != Role.ADMIN.getCode() && role != Role.ORGANIZER.getCode())) {
            throw new BizException(com.lecturesignplatform.common.result.ResultCode.FORBIDDEN,
                    "仅主办方或管理员可检索他人数据");
        }
    }

    // ==================================================================
    // 一、按学号查"参加过的讲座"
    // ==================================================================

    @Operation(summary = "按学号查询学生参加的全部讲座")
    @GetMapping("/student-lectures")
    public Result<Map<String, Object>> studentLectures(@RequestParam String studentNo,
                                                      @RequestParam(defaultValue = "1") int pageNum,
                                                      @RequestParam(defaultValue = "10") int pageSize) {
        requireStaff();
        int size = Math.min(Math.max(pageSize, 1), MAX_PAGE_SIZE);
        int offset = (Math.max(pageNum, 1) - 1) * size;

        List<Map<String, Object>> students = jdbcTemplate.queryForList(
                "select id, username, real_name, student_no, college, class_name "
                        + "from sys_user where deleted = 0 and student_no = ?", studentNo.trim());
        if (students.isEmpty()) {
            throw new BizException(com.lecturesignplatform.common.result.ResultCode.NOT_FOUND,
                    "没有学号为 " + studentNo + " 的学生");
        }
        Map<String, Object> student = students.get(0);
        Long userId = ((Number) student.get("id")).longValue();

        // 只统计"真的占过名额"的状态，CANCELLED / WAITLISTED 单独给数量，不计入参加场次
        String baseSql = """
                from registration r
                join lecture l on l.id = r.lecture_id and l.deleted = 0
                left join checkin_record c on c.registration_id = r.id and c.deleted = 0
                left join feedback f on f.registration_id = r.id and f.deleted = 0
                where r.deleted = 0 and r.user_id = ?
                """;

        Long total = jdbcTemplate.queryForObject(
                "select count(*) " + baseSql
                        + " and r.status in ('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED','NO_SHOW')",
                Long.class, userId);

        List<Map<String, Object>> records = jdbcTemplate.query(
                "select l.id as lectureId, l.title, l.speaker, l.start_time as startTime, l.end_time as endTime, "
                        + "l.location, l.status as lectureStatus, r.status as registrationStatus, "
                        + "r.seat_no as seatNo, r.seat_assign_type as seatAssignType, "
                        + "c.checkin_time as checkinTime, f.score "
                        + baseSql + " order by l.start_time desc limit ? offset ?",
                (rs, i) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("lectureId", rs.getLong("lectureId"));
                    row.put("title", rs.getString("title"));
                    row.put("speaker", rs.getString("speaker"));
                    row.put("startTime", rs.getTimestamp("startTime") == null ? null
                            : rs.getTimestamp("startTime").toLocalDateTime().toString().replace('T', ' '));
                    row.put("endTime", rs.getTimestamp("endTime") == null ? null
                            : rs.getTimestamp("endTime").toLocalDateTime().toString().replace('T', ' '));
                    row.put("location", rs.getString("location"));
                    row.put("lectureStatus", rs.getString("lectureStatus"));
                    row.put("registrationStatus", rs.getString("registrationStatus"));
                    row.put("seatNo", rs.getString("seatNo"));
                    row.put("seatAssignType", rs.getString("seatAssignType"));
                    row.put("checkinTime", rs.getTimestamp("checkinTime") == null ? null
                            : rs.getTimestamp("checkinTime").toLocalDateTime().toString().replace('T', ' '));
                    row.put("score", rs.getObject("score"));
                    return row;
                }, userId, size, offset);

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("participated", total);
        summary.put("checkedIn", jdbcTemplate.queryForObject(
                "select count(*) " + baseSql + " and c.id is not null", Long.class, userId));
        summary.put("noShow", jdbcTemplate.queryForObject(
                "select count(*) " + baseSql + " and r.status = 'NO_SHOW'", Long.class, userId));
        summary.put("cancelled", jdbcTemplate.queryForObject(
                "select count(*) " + baseSql + " and r.status = 'CANCELLED'", Long.class, userId));
        summary.put("waitlisted", jdbcTemplate.queryForObject(
                "select count(*) " + baseSql + " and r.status = 'WAITLISTED'", Long.class, userId));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("student", student);
        result.put("summary", summary);
        result.put("total", total);
        result.put("pageNum", pageNum);
        result.put("pageSize", size);
        result.put("records", records);
        return Result.ok(result);
    }

    // ==================================================================
    // 二、按工号查"举办过的讲座"
    // ==================================================================

    @Operation(summary = "按工号查询主办方举办过的全部讲座")
    @GetMapping("/organizer-lectures")
    public Result<Map<String, Object>> organizerLectures(@RequestParam String employeeNo,
                                                         @RequestParam(defaultValue = "1") int pageNum,
                                                         @RequestParam(defaultValue = "10") int pageSize) {
        requireStaff();
        int size = Math.min(Math.max(pageSize, 1), MAX_PAGE_SIZE);
        int offset = (Math.max(pageNum, 1) - 1) * size;

        List<Map<String, Object>> organizers = jdbcTemplate.queryForList(
                "select id, username, real_name, employee_no, college, phone from sys_user "
                        + "where deleted = 0 and employee_no = ?", employeeNo.trim());
        if (organizers.isEmpty()) {
            throw new BizException(com.lecturesignplatform.common.result.ResultCode.NOT_FOUND,
                    "没有工号为 " + employeeNo + " 的主办方");
        }
        Map<String, Object> organizer = organizers.get(0);
        Long organizerId = ((Number) organizer.get("id")).longValue();

        // 百万级数据下不能用「先对整张 registration 分组再 join」的写法：那等于每次翻页都全表聚合 120 万行。
        // 改成按讲座的相关子查询，主办方名下通常几十~几百场，每场走 idx_reg_lecture_status 索引，总耗时可控。
        String baseSql = """
                from lecture l
                left join venue v on v.id = l.venue_id
                where l.deleted = 0 and l.organizer_id = ?
                """;

        Long total = jdbcTemplate.queryForObject(
                "select count(*) from lecture l where l.deleted = 0 and l.organizer_id = ?",
                Long.class, organizerId);

        List<Map<String, Object>> records = jdbcTemplate.query(
                "select l.id as lectureId, l.title, l.start_time as startTime, l.status, l.capacity, "
                        + "l.location, v.name as venueName, v.capacity as venueCapacity, "
                        + "(select count(*) from registration r where r.lecture_id = l.id and r.deleted = 0 "
                        + "   and r.status in ('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED','NO_SHOW')) as registered, "
                        + "(select count(*) from checkin_record c where c.lecture_id = l.id and c.deleted = 0) as checkedIn "
                        + baseSql + " order by l.start_time desc limit ? offset ?",
                (rs, i) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    long registered = rs.getLong("registered");
                    long checkedIn = rs.getLong("checkedIn");
                    row.put("lectureId", rs.getLong("lectureId"));
                    row.put("title", rs.getString("title"));
                    row.put("startTime", rs.getTimestamp("startTime") == null ? null
                            : rs.getTimestamp("startTime").toLocalDateTime().toString().replace('T', ' '));
                    row.put("status", rs.getString("status"));
                    row.put("capacity", rs.getInt("capacity"));
                    row.put("location", rs.getString("location"));
                    row.put("venueName", rs.getString("venueName"));
                    row.put("venueCapacity", rs.getObject("venueCapacity"));
                    row.put("registered", registered);
                    row.put("checkedIn", checkedIn);
                    row.put("attendanceRate", registered == 0 ? 0.0
                            : Math.round(checkedIn * 1000.0 / registered) / 10.0);
                    return row;
                }, organizerId, size, offset);

        Map<String, Object> summary = new LinkedHashMap<>();
        Long allReg = jdbcTemplate.queryForObject(
                "select count(*) from registration r join lecture l on l.id = r.lecture_id "
                        + "where l.deleted = 0 and l.organizer_id = ? and r.deleted = 0 "
                        + "and r.status in ('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED','NO_SHOW')",
                Long.class, organizerId);
        Long allChk = jdbcTemplate.queryForObject(
                "select count(*) from checkin_record c join lecture l on l.id = c.lecture_id "
                        + "where l.deleted = 0 and l.organizer_id = ? and c.deleted = 0",
                Long.class, organizerId);
        summary.put("lectureCount", total);
        summary.put("registered", allReg);
        summary.put("checkedIn", allChk);
        summary.put("attendanceRate", allReg == null || allReg == 0 ? 0.0
                : Math.round(allChk * 1000.0 / allReg) / 10.0);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("organizer", organizer);
        result.put("summary", summary);
        result.put("total", total);
        result.put("pageNum", pageNum);
        result.put("pageSize", size);
        result.put("records", records);
        return Result.ok(result);
    }

    // ==================================================================
    // 三、候选提示：让用户不用背学号工号
    // ==================================================================

    @Operation(summary = "按姓名/学号/工号搜索用户，用于检索框的候选提示")
    @GetMapping("/users")
    public Result<List<Map<String, Object>>> users(@RequestParam(defaultValue = "") String keyword,
                                                   @RequestParam(defaultValue = "8") int limit) {
        requireStaff();
        String kw = "%" + keyword.trim() + "%";
        int size = Math.min(Math.max(limit, 1), 20);
        List<Map<String, Object>> rows = jdbcTemplate.query(
                "select id, real_name as realName, role_code as roleCode, student_no as studentNo, "
                        + "employee_no as employeeNo, college, class_name as className "
                        + "from sys_user where deleted = 0 and status = 1 "
                        + "and (real_name like ? or username like ? or ifnull(student_no,'') like ? "
                        + "or ifnull(employee_no,'') like ?) order by role_code, id limit ?",
                (rs, i) -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getLong("id"));
                    row.put("realName", rs.getString("realName"));
                    row.put("roleCode", rs.getInt("roleCode"));
                    row.put("studentNo", rs.getString("studentNo"));
                    row.put("employeeNo", rs.getString("employeeNo"));
                    row.put("college", rs.getString("college"));
                    row.put("className", rs.getString("className"));
                    return row;
                }, kw, kw, kw, kw, size);
        return Result.ok(new ArrayList<>(rows));
    }
}
