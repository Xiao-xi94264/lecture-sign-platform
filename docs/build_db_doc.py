# -*- coding: utf-8 -*-
"""生成《数据库技术亮点实现说明》Word 文档。"""
from pathlib import Path

from docx import Document
from docx.enum.section import WD_SECTION
from docx.enum.table import WD_ALIGN_VERTICAL, WD_TABLE_ALIGNMENT
from docx.enum.text import WD_ALIGN_PARAGRAPH, WD_BREAK
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Cm, Pt, RGBColor

OUT = Path(r"D:\学习\大项目\docs\数据库技术亮点实现说明.docx")

doc = Document()

# ---------- 页面 ----------
sec = doc.sections[0]
sec.page_width = Cm(21)
sec.page_height = Cm(29.7)
for attr in ("top_margin", "bottom_margin", "left_margin", "right_margin"):
    setattr(sec, attr, Cm(2.5))

# ---------- 基础样式 ----------
def set_font(run, cn="宋体", en="Times New Roman", size=12, bold=False):
    run.font.name = en
    run.font.size = Pt(size)
    run.font.bold = bold
    run.font.color.rgb = RGBColor(0, 0, 0)
    run._element.rPr.rFonts.set(qn("w:eastAsia"), cn)


normal = doc.styles["Normal"]
normal.font.name = "Times New Roman"
normal.font.size = Pt(12)
normal._element.rPr.rFonts.set(qn("w:eastAsia"), "宋体")
normal.paragraph_format.line_spacing = 1.5
normal.paragraph_format.space_before = Pt(0)
normal.paragraph_format.space_after = Pt(0)


def body(text, indent=True, space_after=0):
    p = doc.add_paragraph()
    p.alignment = WD_ALIGN_PARAGRAPH.JUSTIFY
    p.paragraph_format.line_spacing = 1.5
    p.paragraph_format.space_before = Pt(0)
    p.paragraph_format.space_after = Pt(space_after)
    p.paragraph_format.first_line_indent = Pt(24) if indent else Pt(0)
    r = p.add_run(text)
    set_font(r)
    return p


def code_block(text):
    """等宽小字块，用于放 SQL / 关键代码，保留换行。"""
    for line in text.strip("\n").split("\n"):
        p = doc.add_paragraph()
        p.paragraph_format.left_indent = Pt(24)
        p.paragraph_format.first_line_indent = Pt(0)
        p.paragraph_format.line_spacing = 1.0
        p.paragraph_format.space_before = Pt(0)
        p.paragraph_format.space_after = Pt(0)
        r = p.add_run(line if line else " ")
        set_font(r, cn="宋体", en="Consolas", size=9)
    doc.add_paragraph().paragraph_format.space_after = Pt(0)


def heading(text, level):
    cfg = {
        1: (16, 14, 6),
        2: (14, 11, 5),
        3: (12, 9, 4),
    }[level]
    p = doc.add_paragraph(style=f"Heading {level}")
    p.paragraph_format.space_before = Pt(cfg[1])
    p.paragraph_format.space_after = Pt(cfg[2])
    p.paragraph_format.first_line_indent = Pt(0)
    p.paragraph_format.keep_with_next = True
    r = p.add_run(text)
    set_font(r, cn="黑体", en="Times New Roman", size=cfg[0], bold=True)
    # 显式黑色，避免继承主题蓝
    pPr = p._p.get_or_add_pPr()
    color = OxmlElement("w:color")
    color.set(qn("w:val"), "000000")
    rPr = r._element.get_or_add_rPr()
    rPr.append(color)
    return p


def caption(text):
    p = doc.add_paragraph()
    p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    p.paragraph_format.space_before = Pt(4)
    p.paragraph_format.space_after = Pt(0)
    p.paragraph_format.line_spacing = 1.5
    p.paragraph_format.first_line_indent = Pt(0)
    p.paragraph_format.keep_with_next = True
    r = p.add_run(text)
    set_font(r, size=10.5)


def shade(cell, hexcolor):
    tcPr = cell._tc.get_or_add_tcPr()
    shd = OxmlElement("w:shd")
    shd.set(qn("w:val"), "clear")
    shd.set(qn("w:color"), "auto")
    shd.set(qn("w:fill"), hexcolor)
    tcPr.append(shd)


def add_table(header, rows, widths=None, caption_text=None, align=None):
    if caption_text:
        p = doc.add_paragraph()
        p.alignment = WD_ALIGN_PARAGRAPH.CENTER
        p.paragraph_format.space_before = Pt(6)
        p.paragraph_format.space_after = Pt(4)
        p.paragraph_format.line_spacing = 1.5
        p.paragraph_format.first_line_indent = Pt(0)
        p.paragraph_format.keep_with_next = True
        r = p.add_run(caption_text)
        set_font(r, size=10.5)

    table = doc.add_table(rows=1, cols=len(header))
    table.style = "Table Grid"
    table.alignment = WD_TABLE_ALIGNMENT.CENTER
    table.autofit = False
    tblPr = table._tbl.tblPr
    layout = OxmlElement("w:tblLayout")
    layout.set(qn("w:type"), "fixed")
    tblPr.append(layout)

    if widths:
        for i, w in enumerate(widths):
            table.columns[i].width = Cm(w)

    # 表头
    hdr = table.rows[0]
    trPr = hdr._tr.get_or_add_trPr()
    th = OxmlElement("w:tblHeader")
    trPr.append(th)
    cant = OxmlElement("w:cantSplit")
    trPr.append(cant)
    for i, text in enumerate(header):
        cell = hdr.cells[i]
        cell.vertical_alignment = WD_ALIGN_VERTICAL.CENTER
        shade(cell, "D9D9D9")
        p = cell.paragraphs[0]
        p.alignment = WD_ALIGN_PARAGRAPH.CENTER
        p.paragraph_format.first_line_indent = Pt(0)
        p.paragraph_format.line_spacing = 1.0
        p.paragraph_format.space_before = Pt(0)
        p.paragraph_format.space_after = Pt(0)
        r = p.add_run(text)
        set_font(r, size=10.5, bold=True)

    for data in rows:
        row = table.add_row()
        trPr = row._tr.get_or_add_trPr()
        cant = OxmlElement("w:cantSplit")
        trPr.append(cant)
        for i, text in enumerate(data):
            cell = row.cells[i]
            cell.vertical_alignment = WD_ALIGN_VERTICAL.CENTER
            p = cell.paragraphs[0]
            p.paragraph_format.first_line_indent = Pt(0)
            p.paragraph_format.line_spacing = 1.0
            p.paragraph_format.space_before = Pt(0)
            p.paragraph_format.space_after = Pt(0)
            if align and align[i] == "c":
                p.alignment = WD_ALIGN_PARAGRAPH.CENTER
            elif align and align[i] == "r":
                p.alignment = WD_ALIGN_PARAGRAPH.RIGHT
            else:
                p.alignment = WD_ALIGN_PARAGRAPH.LEFT
            r = p.add_run(str(text))
            set_font(r, size=10.5)
    return table


def toc():
    p = doc.add_paragraph()
    p.paragraph_format.first_line_indent = Pt(0)
    run = p.add_run()
    fldChar = OxmlElement("w:fldChar")
    fldChar.set(qn("w:fldCharType"), "begin")
    instr = OxmlElement("w:instrText")
    instr.set(qn("xml:space"), "preserve")
    instr.text = r'TOC \o "1-2" \h \z \u'
    sep = OxmlElement("w:fldChar")
    sep.set(qn("w:fldCharType"), "separate")
    t = OxmlElement("w:t")
    t.text = "右键此处选择“更新域”即可生成目录。"
    end = OxmlElement("w:fldChar")
    end.set(qn("w:fldCharType"), "end")
    run._r.append(fldChar)
    run._r.append(instr)
    run._r.append(sep)
    run._r.append(t)
    run._r.append(end)
    set_font(run, size=12)


# ---------- 封面 ----------
for _ in range(4):
    p = doc.add_paragraph()
    p.paragraph_format.space_after = Pt(0)

p = doc.add_paragraph()
p.alignment = WD_ALIGN_PARAGRAPH.CENTER
p.paragraph_format.space_after = Pt(18)
r = p.add_run("讲座签到与反馈平台")
set_font(r, cn="黑体", size=18, bold=True)

p = doc.add_paragraph()
p.alignment = WD_ALIGN_PARAGRAPH.CENTER
p.paragraph_format.space_after = Pt(18)
r = p.add_run("数据库技术亮点实现说明")
set_font(r, cn="黑体", size=18, bold=True)

p = doc.add_paragraph()
p.alignment = WD_ALIGN_PARAGRAPH.CENTER
p.paragraph_format.space_after = Pt(12)
r = p.add_run("Vue 3 + Spring Boot 3.3.5 + MySQL 8.0.45（库 LectureSignPlatform）")
set_font(r, cn="楷体", size=12)

for _ in range(6):
    p = doc.add_paragraph()
    p.paragraph_format.space_after = Pt(0)

for line in ("技术环境：MySQL 8.0.45 / Redis 5.0.14.1 / JDK 17",
             "数据规模：约 328 万行业务数据",
             "文档版本：V1.1",
             "编制日期：2026 年 12 月 13 日"):
    p = doc.add_paragraph()
    p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    p.paragraph_format.space_after = Pt(6)
    r = p.add_run(line)
    set_font(r, cn="楷体", size=12)

doc.add_paragraph().add_run().add_break(WD_BREAK.PAGE)

# ---------- 目录 ----------
p = doc.add_paragraph()
p.alignment = WD_ALIGN_PARAGRAPH.CENTER
p.paragraph_format.space_after = Pt(12)
r = p.add_run("目　录")
set_font(r, cn="黑体", size=16, bold=True)
toc()
doc.add_paragraph().add_run().add_break(WD_BREAK.PAGE)

# ================= 正文 =================
heading("1　概述", 1)
body("本项目要求数据库层必须真实用到 8 项技术：事务与行锁、联合索引、唯一约束、SQL 优化、死锁分析、Redis、主从复制、binlog。"
     "为避免“只在文档里写、代码里没有”，本次先把数据规模做到百万级，再逐项落到库表结构、Mapper SQL、Service 事务和运维配置上，"
     "每一项都保留可复现的实测数据，而不是设计意图。")

body("平台业务本体是讲座发布、报名占位、现场签到、会后反馈四段流程，天然存在“名额有限 + 高并发抢报”“统计接口扫全表”两类数据库压力点，"
     "因此这 8 项技术不是外加的装饰，而是被业务逼出来的。下表给出各项技术在项目中的落点，后文逐项展开。")

add_table(
    ["序号", "技术项", "在本项目中的具体落点", "落地位置"],
    [
        ["1", "事务与行锁", "报名占位三道防线：唯一键兜底、SELECT … FOR UPDATE 锁定讲座行、状态机条件更新", "RegistrationService"],
        ["2", "联合索引", "按真实查询最左前缀建 7 条联合索引，覆盖报名、签到、讲座列表与主办方视图", "08_db_features.sql"],
        ["3", "唯一约束", "讲座内一人一单、一座一人、场地座位唯一、学号工号唯一", "建表 DDL"],
        ["4", "SQL 优化", "消除整表派生聚合、倒序截断、补索引消 filesort、缓存热点聚合", "Mapper / Service"],
        ["5", "死锁分析", "复现 1213 死锁并留存 InnoDB 日志段落，代码侧加死锁自动重试切面", "DeadlockRetry 切面"],
        ["6", "Redis", "统计结果缓存、报名防重分布式锁、健康检查探活", "common/cache"],
        ["7", "主从复制", "3306 主库 → 3307 全量从库 → 3309 白名单级联，三级实时同步", "slave.ini / replica.ini"],
        ["8", "binlog", "ROW 格式二进制日志按位点重放，误删数据恢复", "mysqlbinlog"],
    ],
    widths=[1.4, 3.0, 8.6, 3.0],
    caption_text="表1　八项数据库技术与项目落点对照",
    align=["c", "c", "l", "l"],
)

heading("2　数据规模与真实性", 1)
body("百万级数据不是随机生成的假记录堆量。讲座标题、主讲人、主办单位来自 Crossref 的 proceedings-article 元数据，"
     "共抓取 30 万条真实学术会议论文记录；报名、签到、反馈则按讲座容量与时间分布仿真生成，"
     "使“报名人数不超过容量”“签到时间落在讲座开始前后”“只有到场的人才会写反馈”这些业务约束同时成立。")

add_table(
    ["数据表", "行数", "说明"],
    [
        ["lecture", "300,008", "299,998 条来自 Crossref 真实元数据，另有 10 条演示用中文讲座"],
        ["sys_user", "81,212", "80,008 学生 + 1,203 主办方 + 1 管理员"],
        ["registration", "1,594,904", "含已取消、候补等全部状态"],
        ["checkin_record", "1,044,480", "签到记录，归属报名单"],
        ["feedback", "252,916", "平均评分 4.2"],
        ["status_log", "约 330 万", "报名状态机留痕，按报名单逐条回推生成"],
        ["合计", "约 328 万（不含日志）", "另有场地、座位、路线等辅助表"],
    ],
    widths=[3.6, 3.6, 8.8],
    caption_text="表2　核心表数据量（2026-12-13 实查）",
    align=["l", "r", "l"],
)

body("报名状态分布为：已到场 791,558、未到场 377,302、已评价 252,915、已报名 82,227、已取消 71,466、候补 19,436；"
     "孤儿报名（找不到对应讲座或用户）0 条。真实元数据带来的副作用是：Crossref 对这批记录返回的出版日期大量重复，"
     "其中 1995、1997、2002 三个年份聚了 4.7 万场明显错误的日期，不能直接当作开讲日期。"
     "因此对开始时间早于 2021 年的讲座做了整体时间窗搬迁，报名、签到、评价时间按同一位移平移，"
     "最终讲座年份分布落在 2021 至 2027 年，其中未来讲座 18,831 场。")

heading("3　八项技术的实现与证据", 1)

# 3.1
heading("3.1　事务与行锁", 2)
body("报名是本项目唯一的强并发写入点。一场容量 60 的讲座同时涌入上百个请求时，如果只靠应用层先查后插，"
     "必然出现“都查到还剩 1 个名额、于是都插入成功”的超卖。项目用三道数据库防线串起来解决，Redis 锁只作为最外层的瞬时去重。")

body("第一道是唯一约束兜底：registration 表的 uk_lecture_user(lecture_id, user_id) 保证同一学生对同一讲座最多一条记录，"
     "即使并发穿过了上层判断，重复插入也会被数据库直接拒绝。第二道是行锁判定容量：在同一事务内用 SELECT … FOR UPDATE 锁定讲座行，"
     "把“已占位数量统计 + 是否已满”放在锁内完成，后续请求必须排队等待，读到的是最新占位数。"
     "第三道是状态机条件更新：状态流转写成带状态条件的 UPDATE，受影响行数为 0 即表示状态已被他人改变，直接失败返回。")

code_block("""
-- 第二道防线：锁住讲座行后再统计占位，锁释放即提交
SELECT capacity FROM lecture WHERE id = #{lectureId} FOR UPDATE;

SELECT COUNT(*) FROM registration
 WHERE lecture_id = #{lectureId} AND deleted = 0
   AND status IN ('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED');
""")

body("实测结论：讲座 2010（容量 50）45 并发抢报，44 个成功、1 个返回业务码 40002（该用户已报过），实际占位 44，未超容量；"
     "讲座 10284742（容量 60）80 并发，全部返回 200，最终数据库内 REGISTERED 60 条、WAITLISTED 24 条，"
     "占位数量恰好等于容量 60，既没有超卖，也不存在 (lecture_id, user_id) 重复对。")

# 3.2
heading("3.2　联合索引", 2)
body("索引不是按字段数量凑的，而是按项目里真实出现过的查询条件建的。四条最核心的联合索引及其服务对象如下表，"
     "最左前缀与查询条件严格对齐，避免建了却用不上。")

add_table(
    ["索引名", "字段顺序", "服务的查询"],
    [
        ["idx_reg_user_status_lecture", "user_id, status, lecture_id", "学生“我的报名”按状态筛选并关联讲座"],
        ["idx_reg_status_applied", "status, applied_at", "统计页按状态 + 时间区间聚合"],
        ["idx_reg_lecture_status", "lecture_id, status", "单场讲座占位统计、报名人数回填"],
        ["idx_chk_lecture_time", "lecture_id, checkin_time", "按讲座查签到明细、签到时间分布"],
        ["idx_lec_status_start", "status, start_time", "讲座列表按状态筛选并按开讲时间排序"],
        ["idx_lec_organizer_status_start", "organizer_id, status, start_time", "主办方工作台按状态看自己名下讲座"],
        ["idx_lec_create_id", "create_time, id", "后台分页排序，消除 filesort"],
    ],
    widths=[6.2, 5.4, 5.4],
    caption_text="表3　核心联合索引及其服务对象",
    align=["l", "l", "l"],
)

body("前四条在建表时就随数据一起建立，耗时 25 秒；讲座表三条在 30 万行数据基础上补建，耗时 39.7 秒。"
     "idx_lec_create_id 是性能排查过程中补上的：分页列表按 create_time 排序时，"
     "只有单列索引便会退化为“取全部行再排序”，加上 id 组成联合索引后排序可完全由索引顺序提供。")

# 3.3
heading("3.3　唯一约束", 2)
body("唯一约束在本项目里承担两类职责：既表达业务规则，也在并发下充当最后一道正确性保证。"
     "四组约束分别对应四条不可违反的业务事实，其中前两条直接参与抢报防重与选座防重。")

add_table(
    ["约束", "所在表", "表达的业务规则"],
    [
        ["uk_lecture_user", "registration", "同一学生对同一讲座只能有一条报名记录"],
        ["uk_lecture_seat", "registration", "同一讲座的同一个座位只能被一张报名单占用"],
        ["uk_venue_seat", "venue_seat", "同一场地内座位号唯一"],
        ["学号 / 工号唯一", "sys_user", "账号与真实身份一一对应，不允许重复注册"],
        ["sign_code 唯一", "lecture", "每场讲座的签到码全局唯一，可用于扫码定位讲座"],
    ],
    widths=[4.2, 3.4, 9.4],
    caption_text="表4　唯一约束与对应业务规则",
    align=["l", "l", "l"],
)

body("这些约束在数据导入阶段就已经发挥过作用：30 万条讲座中有 2 条签到码与已有记录重复，导入时被唯一键直接拒绝，"
     "最终入库 299,998 条。这比事后写脚本查重更可靠——约束在数据库层，任何写入路径都绕不过去。"
     "并发压测后复查 (lecture_id, user_id) 组合，重复对为 0 条。")

# 3.4
heading("3.4　SQL 优化", 2)
body("百万级数据灌入后，原先在几千行数据上跑得很顺的 SQL 开始暴露问题，最典型的三个接口分别耗时 27.5 秒、32.4 秒和 8.5 秒。"
     "优化按“先看执行计划、再决定改 SQL 还是加索引、最后才考虑缓存”的顺序推进，避免用缓存掩盖慢查询。")

heading("3.4.1　消除整表派生聚合", 3)
body("主办方讲座列表原写法是先把整张 registration 表按讲座分组、整张 checkin_record 表按讲座分组，再与讲座表左连接。"
     "这个派生表与主办方无关，却要为每一页查询聚合 120 万行报名和 85 万行签到。"
     "改法是把聚合从“先聚合全表再连接”改为“按讲座的相关子查询”：主办方名下通常只有几十到几百场讲座，"
     "每场按 idx_reg_lecture_status 索引取数，总代价与全库数据量脱钩，统计总数也改为只查 lecture 表。")

code_block("""
-- 改前：整表分组派生，每翻一页都全表聚合
left join (select lecture_id, count(*) from registration group by lecture_id) rc
       on rc.lecture_id = l.id

-- 改后：按讲座的相关子查询，命中 idx_reg_lecture_status
(select count(*) from registration r
  where r.lecture_id = l.id and r.deleted = 0
    and r.status in ('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED','NO_SHOW')) as registered
""")

heading("3.4.2　倒序截断替代全量返回", 3)
body("到场率柱状图原来会把 30 万场讲座全部算出来返回，再为每个讲座回填标题，形成 30 万次 IN 查询。"
     "一屏柱状图最多展示十几根柱子，因此改为在 SQL 内按报名数倒序取前 15 场（上限 50，可由 limit 参数调整），"
     "签到数也只针对这 15 场查询，命中 idx_chk_lecture_time，返回结果语义不变但代价恒定。")

heading("3.4.3　热点聚合走缓存", 3)
body("统计总览接口必须扫整张报名表求和，属于典型的“热点但可容忍延迟”查询：卡片数字晚 1 分钟更新对使用者没有影响，"
     "所以对总览与到场率分别设置 60 秒与 30 秒的 Redis 缓存，冷启动后由定时任务预热。"
     "需要强调的是，缓存只加在这类聚合读接口上，报名写入路径不做缓存，避免缓存与数据库不一致。")

add_table(
    ["接口", "优化前", "优化后（冷）", "优化后（缓存命中）", "手段"],
    [
        ["/query/organizer-lectures", "27,526 ms", "24 ms", "—", "相关子查询替代整表派生"],
        ["/stats/attendance-rate", "32,402 ms", "4,593 ms", "9 ms", "倒序截断 + 缓存"],
        ["/stats/overview", "8,450 ms", "7,960 ms", "8 ms", "Redis 缓存 60 秒"],
        ["学生“我的报名”", "1.41 ms", "0.06 ms", "—", "走 idx_reg_user_status_lecture"],
        ["讲座列表第 1 页", "1,806 ms", "249 ms", "—", "idx_lec_create_id 消 filesort"],
        ["按状态分组统计", "8.2 s", "6.1 s", "14 ms", "缓存 + 缓冲池扩容"],
    ],
    widths=[5.4, 3.0, 3.2, 3.4, 3.0],
    caption_text="表5　慢接口优化前后实测对比（单位：毫秒）",
    align=["l", "r", "r", "r", "l"],
)

body("另有一项参数级优化：innodb_buffer_pool_size 从默认 128 MB 运行时调至 2 GB（机器内存 15.7 GB），"
     "按状态分组统计从 66 秒降至 8 秒量级。此项通过 SET GLOBAL 生效，服务重启后会回到默认值，"
     "持久化需修改 my.ini，而当前运行账号对 MySQL 配置文件无写权限，已在第 5 章遗留问题中列明。")

body("关键词模糊搜索仍是 4.7 秒，因为 LIKE '%关键词%' 前导通配符无法使用 B+ 树索引，属于已知取舍："
     "讲座标题检索是低频操作，若确需优化应引入全文索引或独立检索引擎，本次不为此增加系统复杂度。")

# 3.5
heading("3.5　死锁分析", 2)
body("死锁分析分两步：先在真实环境里造出死锁并留下证据，再把处理方式工程化到代码中，而不是靠重启数据库了事。")

body("复现方式为两个客户端会话交叉更新两行数据：会话 A 先锁 dl_a 再请求 dl_b，会话 B 先锁 dl_b 再请求 dl_a，"
     "双方各持一把 X 锁并等待对方，InnoDB 检测到环路后回滚其中一个事务，B 会话收到 ERROR 1213。"
     "SHOW ENGINE INNODB STATUS 中的 LATEST DETECTED DEADLOCK 段落完整记录了发生时间、两个事务 ID、"
     "各自持有的锁与正在等待的锁，已原样保存为项目文档 db-deadlock-log.txt，关键片段如下。")

code_block("""
LATEST DETECTED DEADLOCK
2026-12-10 20:26:45 0x32b8
*** (1) TRANSACTION: TRANSACTION 16268702 ... UPDATE dl_b SET v=v+1 WHERE id=1
*** (1) HOLDS THE LOCK(S):
  index PRIMARY of table `lecturesignplatform`.`dl_a` lock_mode X locks rec but not gap
*** (1) WAITING FOR THIS LOCK TO BE GRANTED:
  index PRIMARY of table `lecturesignplatform`.`dl_b` lock_mode X locks rec but not gap waiting
*** (2) TRANSACTION: TRANSACTION 16268703 ... UPDATE dl_a SET v=v+1 WHERE id=1
*** (2) HOLDS: dl_b 的 X 锁　　WAITING: dl_a 的 X 锁
""")

body("读日志的方法是固定三步：看两个事务各自最后执行的 SQL，看 HOLDS 段确认已持有的锁，看 WAITING 段确认正在等谁的锁。"
     "本例结论很明确——两个事务以相反顺序访问同一组资源，形成环。对应的预防原则是：涉及多行多表的写入一律按固定顺序加锁，"
     "单行更新尽量缩短事务，不在事务内做远程调用或耗时计算。")

body("代码侧的工程化处理是 @DeadlockRetry 注解加切面：切面顺序设为最高优先级加 100，确保包在事务切面外层，"
     "重试时是新事务；识别到 1213、1205 或 DeadlockLoser 异常后，等待 20 至 80 毫秒随机时长再重试，最多 3 次。"
     "随机退避是为了避免两个事务同时重试、再次撞车。该注解已标注在报名方法上。")

# 3.6
heading("3.6　Redis", 2)
body("Redis 在本项目承担三项职责，均以“能降级”为前提接入，避免引入缓存后反而降低可用性。")

body("第一项是统计结果缓存。状态分布、按讲座签到、场地使用率、签到时段四张图以及统计总览、到场率都走缓存，"
     "键名按业务维度拼接（如 stats:visual:status、stats:overview:all:all），有效期 30 至 60 秒；"
     "同时增加预热任务，服务启动 20 秒后开始、每 120 秒刷新一次，用户首次访问即可命中，不必等第一个请求去扛冷查询。")

body("第二项是报名防重分布式锁。键为 lock:reg:{lectureId}:{userId}，通过 SET NX PX 加 3 秒过期时间，"
     "释放时用 Lua 脚本校验持有者后删除，保证不会误删他人的锁。定位很清楚：它只挡同一用户连续点击产生的瞬时重复请求，"
     "真正的数据一致性仍由 InnoDB 行锁和唯一约束保证。当 Redis 不可用时，加锁逻辑返回降级标记，写路径继续走数据库行锁，"
     "业务不中断，只是失去这层前置过滤。")

body("第三项是探活。健康检查接口在原有 database 字段之外增加 redis 字段，运维可一眼看出依赖状态。实测返回 database 为 UP、redis 为 UP。")

body("缓存带来的收益是可量化的：按讲座签到统计从冷态 5,544 毫秒降到缓存命中的 14 毫秒，签到时段分布 7 毫秒，"
     "场地使用率 12 毫秒；统计总览从 7,960 毫秒降到 8 毫秒。")

# 3.7
heading("3.7　主从复制", 2)
body("复制链路是三级结构：3306 作为主库（server_id=1，项目正式库），3307 作为从库（server_id=2，全量同步），"
     "3309 作为级联从库（server_id=3，以 replicate-do-table 白名单只同步场地、座位、讲座分类、用户四张核心表）。"
     "这样既演示了“一主多从 + 级联复制”，也用白名单说明真实架构里“按需同步、不把百万级明细复制到分析节点”的做法。")

body("搭建过程中遇到并修掉了一个真实故障：项目主库 3306 的 my.ini 里残留 binlog-do-db=test，"
     "意味着只有 test 库的写操作会写进二进制日志，业务库的插入、更新根本不产生 binlog，"
     "从库即使配置完全正确也永远追不上。该参数是启动参数，不能运行时修改，"
     "最终通过管理员权限把该行注释掉并重启 MySQL80 解决；重启后新增的 BLUEDELL-bin.000127 起，业务库变更正常入日志。")

body("从库初始数据用 mysqldump --single-transaction --source-data=2 导出的全量快照（约 625 MB、2.0 GB 数据），"
     "位点直接取自 dump 文件头部的 CHANGE MASTER 注释，导入完成后按该位点启动复制，避免“凭经验猜位点”导致 1032 报错。"
     "复制账号 repl 只授予 REPLICATION SLAVE 与 REPLICATION CLIENT，遵循最小权限原则。")

body("验证方式是在主库写入再逐级回查：主库建表并插入一行，3 秒内 3307 可查到；"
     "再往 venue_seat 插入一条座位记录，3306 写入后 3307 与 3309 均可查到，删除后三级同时消失。"
     "SHOW REPLICA STATUS 显示两个从库的 IO 线程与 SQL 线程均为 Yes、Seconds_Behind_Source 为 0、Last_Error 为空。")

body("全量导入后再接续复制时还遇到一次 1062 重复主键：快照里已经含有上一轮批量补数据的部分行，"
     "而 binlog 又从同一批数据的起点开始重放，从库回放到第 60 万字节处报 Duplicate entry for key PRIMARY。"
     "这类“快照与新日志区间重叠”属于典型的位点错位问题，处理方式是把 3307 的回放模式改成 replica_exec_mode=IDEMPOTENT，"
     "让重复主键事件被跳过，再按表核对行数：status_log 约 334 万、registration 1,594,904、checkin_record 1,044,480、"
     "feedback 252,916，三级完全一致。")
body("这里踩过一个值得写下来的坑：追平后曾把回放模式改回 STRICT，结果两天后又一次批量补数产生了同类重复事件，"
     "SQL 线程当场停下并且此后再没有自己恢复——SHOW REPLICA STATUS 里 Replica_SQL_Running 变成 No，"
     "但 IO 线程仍是 Yes，从表面看“复制还在跑”，实际已经停摆两天，只能靠逐表比 COUNT 才发现。"
     "最终选择在从库常驻 IDEMPOTENT：重复事件被跳过而不是中断复制，行数用核对来保证收敛。"
     "如果要求强一致，正确做法是配 GTID + 官方的跳过机制并加监控告警，而不是靠人想起来去看状态。")

body("开机自启也补齐了：3306 是启动类型为“自动”的 Windows 服务 MySQL80；"
     "3307 与 3309 是手工拉起的 mysqld 进程，改为由脚本 start-db-cluster.bat 统一拉起，"
     "脚本先用 netstat 判断端口是否已在监听、避免重复启动，再由一个开机触发、SYSTEM 身份的计划任务 LSP-DB-Cluster 调起，"
     "同时在当前用户的注册表 Run 项里放了一份登录触发的兜底。重启机器后无需登录即可复制就绪。")
body("同一个脚本也把 Redis（6379）一并管起来了：缓存服务挂掉时后端只会降级回源，页面不报错，"
     "但统计接口会从毫秒级退回几十秒，演示时极易被误判成“系统慢”。脚本现在先探测 6379 是否在监听，"
     "没有就用 redis.windows.conf 拉起，随后用 redis-cli ping 把结果写进 redis-boot.log，"
     "开机后一条命令即可确认缓存是否真的起来了。")

# 3.8
heading("3.8　binlog 与误删恢复", 2)
body("二进制日志的演示目标是回答一个具体问题：数据被误删之后，能不能只靠 binlog 找回来。"
     "演示库采用 ROW 格式记录行级变更，流程为“记录起点位点、写入数据、记录终点位点、模拟误删、按位点区间抽取并重放”。"
     "由于 3.7 已去掉主库的库过滤，这套流程现在既能在 3307 上做，也可以直接在正式库 3306 上做。")

code_block("""
-- 1) 记录起始位点 P0（示例 361895687）
SHOW MASTER STATUS;
-- 2) 正常写入三行业务数据：签到台就绪、二维码已生成、志愿者到位
INSERT INTO t_binlog_demo (content) VALUES (...);
-- 3) 记录结束位点 P1（示例 361896070），此时不做任何备份
SHOW MASTER STATUS;
-- 4) 模拟误操作：数据被全部删除，表内行数为 0
DELETE FROM t_binlog_demo;
-- 5) 按位点区间抽取变更并生成重放脚本
mysqlbinlog --read-from-remote-server --start-position=361895687 \\
            --stop-position=361896070 slave-bin.000002 > replay.sql
-- 6) 重放，三条记录全部找回
mysql -h127.0.0.1 -P3307 -uroot < replay.sql
""")

body("本次抽取生成 54 行重放语句，回放后三条记录完整恢复。过程中踩到两个必须记录的坑："
     "一是数据目录无读权限，mysqlbinlog 必须加 --read-from-remote-server 走网络读取，直接读文件会失败；"
     "二是起始位点必须取在 INSERT 之前，第一次演示把起点取在插入之后，重放出来的是那条 DELETE，"
     "回放时报 ERROR 1032 找不到要删除的行——这也从反面说明按位点恢复对位点精度极其敏感，"
     "真实运维中应配合全量备份加位点记录，形成“全备 + binlog 增量”的恢复链条。")

# 4
heading("4　性能验证汇总", 1)
body("上述改动完成后，后端重新打包并重启，在 328 万行数据上复测全部关键接口，结果如表 6。"
     "所有数字均为单机实测，未做任何数据裁剪。")

add_table(
    ["接口", "实测耗时", "说明"],
    [
        ["/api/health", "毫秒级", "database 与 redis 均为 UP"],
        ["/stats/overview（缓存命中）", "8 ms", "冷态 7,960 ms"],
        ["/stats/attendance-rate（缓存命中）", "9 ms", "冷态 4,593 ms，返回前 15 场"],
        ["/query/organizer-lectures", "24 ms", "原 27,526 ms"],
        ["/query/users", "14 ms", "按人检索"],
        ["/query/student-lectures", "30 ms", "学生端列表"],
    ],
    widths=[7.6, 3.2, 7.2],
    caption_text="表6　优化后接口实测耗时",
    align=["l", "r", "l"],
)

# 5
heading("5　角色权限矩阵与数据可见性", 1)
body("系统只有三种角色：学生（role_code=1）、主办方（role_code=2）、管理员（role_code=3），"
     "但三者的差别不止“能不能点某个按钮”，还包括“能看到哪些数据”。权限如果只做前端隐藏，"
     "任何一次直接调接口都会越权，因此本项目把权限拆成三层依次收敛：认证、接口授权、数据范围。")

body("第一层认证在 JWT 过滤器完成：登录后签发带 userId 与 roleCode 的 token，"
     "请求进入过滤器时校验签名与有效期，失败直接返回 10003 未登录。"
     "第二层接口授权在控制器与路由上声明角色，后端用角色注解拦截、前端用路由 meta.roles 守卫，"
     "两层都拒绝才算真正拦住。第三层是数据范围收敛，落在 Service 里：同样是查讲座列表，"
     "学生只能拿到已发布且未开始的场次，主办方拿到自己名下的全部（含草稿），管理员拿到全站。")

add_table(
    ["功能", "学生", "主办方", "管理员", "数据范围落点"],
    [
        ["浏览讲座列表", "仅已发布", "本人名下全部", "全站", "LectureServiceImpl 三档可见性"],
        ["报名 / 取消 / 候补", "本人", "—", "—", "RegistrationService 校验 user_id"],
        ["选座位", "本人报名单", "—", "可按讲座代排", "SeatService + uk_lecture_seat"],
        ["扫码/签到码核销", "—", "本人讲座", "全站", "CheckinService 校验 lecture.organizer_id"],
        ["发布 / 编辑 / 上下架讲座", "—", "本人讲座", "全站", "LectureService 归属校验"],
        ["统计总览与到场率", "—", "仅本人（organizerId 强制注入）", "全站", "StatsService / StatsMapper"],
        ["查看评价", "本人提交的", "本人讲座收到的", "全站", "GET /api/feedbacks/mine 按角色换 SQL"],
        ["场地 / 座位图 / 路线", "只读", "只读", "增删改", "VenueController 角色注解"],
        ["按人检索 / 候补管理", "—", "—", "全站", "QueryController 仅管理员"],
    ],
    widths=[4.2, 2.2, 3.2, 2.2, 4.2],
    caption_text="表7　角色权限矩阵（功能 × 角色 × 数据范围）",
    align=["l", "c", "c", "c", "l"],
)

body("“数据范围”这一列是这套设计的重点，也是最容易出问题的地方。以统计为例，主办方的 /api/stats/overview 不接受前端传来的 organizerId，"
     "而是从 token 里取当前用户 ID 强制注入 SQL，前端改参数也查不到别人的数据；"
     "管理员走同一套接口，只是 organizerId 传 null 时不过滤。评价接口同理："
     "一个 /feedbacks/mine，学生查自己提交的、主办方查自己讲座收到的、管理员查全站，"
     "由 Service 根据角色选择不同的 Mapper 方法，而不是把三种列表拼成一个接口再靠前端筛。")

body("前端不再“全量渲染再隐藏”，而是按角色裁剪：菜单在 MainLayout 里按角色生成，"
     "同一路由用 meta.titleByRole 换标题（例如 /lectures 对学生是“讲座列表”、对主办方是“我的讲座”），"
     "路由守卫再按 meta.roles 拦一次。主办方侧边栏最终只保留六项：工作台、签到核销、我的讲座、我的评价、数据统计、场地路线，"
     "把“发布讲座、开始签到、看自己讲座的到场情况、场地路线”这四件主办方真正要做的事放在首屏。")

body("与权限相关的数据也做了对齐：评价表只允许“到场过的报名单”写入，一条报名单最多一条评价（uk_registration），"
     "所以主办方看到的评价数天然等于他名下讲座的到场评价数，不会出现“没来的人也能评分”这类数据。")

# 6
heading("6　遗留问题与改进方向", 1)
body("以下三项是当前实现的真实边界，写在这里是为了避免答辩时被当作“没考虑到”。")

body("第一，缓冲池扩容不持久。innodb_buffer_pool_size 的 2 GB 设置只在当前运行期内有效，MySQL 服务重启后回到 128 MB，"
     "统计查询会重新变慢。根本解法是修改 my.ini 并重启服务，当前账号对该配置文件无写权限，需要管理员操作。", indent=True)
body("第二，自建实例仍属演示环境。3307 与 3309 的数据目录在本地磁盘，已配置开机自启，但未做故障切换与读写分离路由，"
     "后端仍只连主库；真实生产需要 MHA / Orchestrator 一类组件接管主从切换。")
body("第三，关键词模糊搜索仍是全表扫描。LIKE 前导通配符无法走索引，当前以低频容忍；后续可考虑 MySQL 全文索引或独立检索组件。")

body("从技术验证角度看，8 项要求已全部在代码、库表与运维配置中落地，并各自留下了可复现的证据："
     "并发压测数据、索引清单、约束拦截记录、优化前后耗时对比、InnoDB 死锁原文、缓存命中耗时、"
     "三级复制状态与位点重放脚本，以及覆盖三端的角色权限矩阵。")

doc.save(str(OUT))
print("saved:", OUT)
