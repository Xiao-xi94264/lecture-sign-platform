package com.lecturesignplatform.ai.service;

import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 语义层：把"人能听懂的业务词"接到"库里真实的表名列名"。
 *
 * <p>这是整个 NL2SQL 的地基，也是它跟"随便找个大模型让它写 SQL"最大的区别：
 * 大模型不知道我们库里叫 {@code registration} 不叫 {@code enroll}，不知道
 * "已签到"在库里是 {@code ATTENDED} 而不是 {@code CHECKED_IN}。这些口径如果不由
 * 语义层固定下来，模型每次都自由发挥，同一个问题今天一个数明天一个数，
 * 报表就没人敢用。</p>
 *
 * <p>三份内容：</p>
 * <ol>
 *   <li>{@link #ALLOWED_TABLES} —— 可以被查询的表白名单（安全守卫的白名单来源）</li>
 *   <li>{@link #SCHEMA_PROMPT} —— 给大模型的结构提示词，字段与口径一次性讲清</li>
 *   <li>{@link #STATUS_LEXICON} —— 中文说法到状态码的对照，规则引擎与解释文案共用</li>
 * </ol>
 */
@Component
public class SemanticCatalog {

    /**
     * 可查询表白名单。
     *
     * <p>只放业务只读表，故意<b>不含</b> {@code sys_user.password} 之外的口径问题：
     * 用户表本身要查（活跃度、主办方工作量），但密码列由字段白名单在守卫层再挡一次。
     * 实验残留表（dl_a / dl_b / t_binlog_demo / venue_seat_bak_*）一律不进来。</p>
     */
    public static final Set<String> ALLOWED_TABLES = Set.of(
            "registration", "lecture", "checkin_record", "feedback",
            "sys_user", "venue", "venue_seat", "venue_route",
            "lecture_category", "lecture_material", "status_log", "notification");

    /**
     * 不允许出现在 SELECT 列表里的字段。
     *
     * <p>表名白名单只能挡住"不查别的表"，挡不住 {@code select password from sys_user}。
     * 密码是 bcrypt 摘要，泄露了也能被离线爆破，所以这一层必须单独挡。</p>
     */
    public static final Set<String> FORBIDDEN_COLUMNS = Set.of("password", "jwt_secret", "salt");

    /**
     * 中文说法 → registration.status 取值。
     *
     * <p>这里最容易出错的是"已签到"：业务上学生签到后状态会先落 CHECKED_IN，
     * 讲座结束后由定时任务推进到 ATTENDED，所以统计"到场"必须把三个状态都算上，
     * 只认 CHECKED_IN 会得到接近于 0 的数（线上快照里只剩 1 行 CHECKED_IN）。</p>
     */
    public static final Map<String, String> STATUS_LEXICON = new LinkedHashMap<>();

    static {
        STATUS_LEXICON.put("候补", "WAITLISTED");
        STATUS_LEXICON.put("排队", "WAITLISTED");
        STATUS_LEXICON.put("待签到", "REGISTERED");
        STATUS_LEXICON.put("已报名", "REGISTERED");
        STATUS_LEXICON.put("已签到", "CHECKED_IN");
        STATUS_LEXICON.put("已听讲", "ATTENDED");
        STATUS_LEXICON.put("已评价", "EVALUATED");
        STATUS_LEXICON.put("未到场", "NO_SHOW");
        STATUS_LEXICON.put("爽约", "NO_SHOW");
        STATUS_LEXICON.put("已取消", "CANCELLED");
        STATUS_LEXICON.put("已归档", "ARCHIVED");
    }

    /** "到场"口径：三个状态任一成立即视为人真的来过 */
    public static final String ATTENDED_STATUS_SQL =
            "('CHECKED_IN','ATTENDED','EVALUATED')";

    /** "占过名额"口径：分母用它，不包含已释放名额的 CANCELLED 和从未占位的 WAITLISTED */
    public static final String OCCUPIED_STATUS_SQL =
            "('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED')";

    /** "应到"口径：占过名额 + 该来没来 */
    public static final String EXPECTED_STATUS_SQL =
            "('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED','NO_SHOW')";

    /**
     * 给大模型的结构提示词。
     *
     * <p>写进提示词的不是"表结构"而是"口径"：状态机怎么流转、哪些状态算到场、
     * 逻辑删除怎么处理。模型最容易犯的三个错（把 CANCELLED 算进报名、忘了 deleted = 0、
     * 对索引列套 DATE()）都在这段里点了名。</p>
     */
    public static final String SCHEMA_PROMPT = """
            你是 MySQL 8.0 查询生成器，只为"讲座签到与反馈平台"生成只读 SELECT。

            == 表与关键列 ==
            lecture(id, title, speaker, category_id, organizer_id, venue_id, location,
                    start_time, end_time, capacity, status, deleted)
            registration(id, lecture_id, user_id, status, queue_no, seat_no,
                    seat_assign_type, applied_at, create_time, deleted)
            checkin_record(id, registration_id, lecture_id, checkin_time, checkin_method, deleted)
            feedback(id, registration_id, lecture_id, score, content, anonymous, create_time, deleted)
            sys_user(id, username, real_name, student_no, employee_no, role_code, class_name, college, deleted)
            venue(id, name, building, floor, room_no, capacity, type, deleted)

            == 口径（必须遵守）==
            1. 所有业务表都要带 deleted = 0。
            2. registration.status 取值：WAITLISTED / REGISTERED / CHECKED_IN /
               ATTENDED / EVALUATED / NO_SHOW / CANCELLED / ARCHIVED。
            3. "到场/签到" = status IN ('CHECKED_IN','ATTENDED','EVALUATED')，
               不要只写 CHECKED_IN。
            4. "报名人数/占位" = status IN ('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED')，
               不含 CANCELLED 与 WAITLISTED。
            5. "出勤率" = 到场 / (占位 + NO_SHOW)，分母必须含 NO_SHOW，否则恒为 100%。
            6. 时间过滤用裸列区间比较（applied_at >= ? AND applied_at < ?），
               不要写 DATE(applied_at) = ?，那会让索引失效。
            7. lecture.status 是 0-5 的整数（0 草稿 1 已发布 2 已截止 3 进行中 4 已结束 5 已归档）。
            8. 数据量百万级，任何明细查询都要 LIMIT，聚合查询优先按 lecture_id / user_id 走索引。

            == 输出要求 ==
            只输出一条 SQL，不要解释，不要 Markdown 代码块，不要分号结尾。
            列别名用中文（用反引号包住），例如 count(*) AS `报名人数`。""";

    /**
     * 少样本示例：给模型看 3 条"问题 → SQL"的对照。
     *
     * <p>只为 3 条而不是 10 条，是因为提示词越长模型越容易忽略前面的约束；
     * 这 3 条分别演示了"聚合 + 中文别名""时间区间""比率计算"三种典型写法。</p>
     */
    public static final List<String> FEW_SHOTS = List.of(
            "问：最近 30 天每天新增多少报名\n"
                    + "答：SELECT DATE(applied_at) AS `日期`, COUNT(*) AS `报名数` FROM registration "
                    + "WHERE deleted = 0 AND status <> 'CANCELLED' AND applied_at >= DATE_SUB(CURDATE(), INTERVAL 30 DAY) "
                    + "GROUP BY DATE(applied_at) ORDER BY `日期` LIMIT 60",

            "问：报名人数最多的 5 场讲座\n"
                    + "答：SELECT l.title AS `讲座`, COUNT(*) AS `报名人数` FROM lecture l JOIN registration r "
                    + "ON r.lecture_id = l.id AND r.deleted = 0 AND r.status IN ('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED') "
                    + "WHERE l.deleted = 0 GROUP BY l.id, l.title ORDER BY `报名人数` DESC LIMIT 5",

            "问：各状态的报名数量分布\n"
                    + "答：SELECT status AS `状态`, COUNT(*) AS `数量` FROM registration "
                    + "WHERE deleted = 0 GROUP BY status ORDER BY `数量` DESC LIMIT 20");

    /** 暴露给前端做"示例问题"按钮，用户不用猜能问什么 */
    public static final List<String> SAMPLE_QUESTIONS = List.of(
            "全站数据总览",
            "报名状态分布",
            "报名人数最多的 10 场讲座",
            "最近 30 天每天新增多少报名",
            "出勤率最低的 10 场讲座",
            "候补人数最多的 10 场讲座",
            "评分分布和平均分",
            "各场地承接了多少场讲座",
            "参与讲座最多的 20 个学生",
            "有没有讲座超卖",
            "各主办方发布了多少场讲座");

    /** 表的中文名，用于解释文案 */
    public static Map<String, String> tableLabels() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("lecture", "讲座");
        m.put("registration", "报名");
        m.put("checkin_record", "签到记录");
        m.put("feedback", "评价");
        m.put("sys_user", "用户");
        m.put("venue", "场地");
        return m;
    }
}
