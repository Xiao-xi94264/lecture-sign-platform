package com.lecturesignplatform.common.result;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;

/**
 * 分页查询入参基类。各业务域的查询 DTO 继承它即可，不要自己重复定义 page / pageSize。
 *
 * <pre>
 * public class LectureQuery extends PageQuery {
 *     private String keyword;
 *     private Integer status;
 * }
 * </pre>
 */
@Data
public class PageQuery {

    /** 页码，从 1 开始 */
    @Min(value = 1, message = "页码不能小于 1")
    private long page = 1L;

    /** 每页条数，默认 10，上限 100（防止有人传超大值拖垮数据库） */
    @Min(value = 1, message = "每页条数不能小于 1")
    @Max(value = 100, message = "每页条数不能超过 100")
    private long pageSize = 10L;
}
