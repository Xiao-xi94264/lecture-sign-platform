package com.lecturesignplatform.registration.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 报名列表查询条件（我的报名 / 某讲座报名列表 / 候补队列 三处共用）。
 *
 * @author lhg
 */
@Data
@Schema(description = "报名列表查询条件")
public class RegistrationQueryDTO {

    @Schema(description = "页码，从 1 开始")
    private Integer page = 1;

    @Schema(description = "每页条数，默认 10，上限 100")
    private Integer pageSize = 10;

    @Schema(description = "状态过滤，留空为全部；取值同 RegistrationStatus")
    private String status;

    @Schema(description = "讲座ID过滤（我的报名页可按讲座筛）")
    private Long lectureId;

    @Schema(description = "关键字：按报名单备注模糊匹配")
    private String keyword;

    /** 归一化后的页码，越界一律回落到 1，避免 LIMIT 负数 */
    public int safePage() {
        return page == null || page < 1 ? 1 : page;
    }

    /** 归一化后的每页条数，上限 100（契约要求） */
    public int safePageSize() {
        int size = pageSize == null ? 10 : pageSize;
        if (size < 1) {
            return 10;
        }
        return Math.min(size, 100);
    }
}