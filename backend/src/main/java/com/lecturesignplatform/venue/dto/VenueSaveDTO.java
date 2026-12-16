package com.lecturesignplatform.venue.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 场地新增/修改入参。
 *
 * <p>没有 {@code status} 字段：新建默认可用，启停走单独的接口，
 * 避免"编辑资料时手滑把场地停用"。
 */
@Data
public class VenueSaveDTO {

    @NotBlank(message = "请输入场地名称")
    @Size(max = 80, message = "名称不能超过 80 字")
    private String name;

    @NotBlank(message = "请输入楼栋")
    @Size(max = 50, message = "楼栋名过长")
    private String building;

    @NotNull(message = "请输入楼层")
    @Min(value = -3, message = "楼层不合法")
    @Max(value = 120, message = "楼层不合法")
    private Integer floor;

    @NotBlank(message = "请输入房间号")
    @Size(max = 20, message = "房间号过长")
    private String roomNo;

    /** 位置描述，可空；用于列表里补充"怎么走" */
    @Size(max = 200, message = "位置描述不能超过 200 字")
    private String locationDesc;

    /** 1 教室 2 讲堂 3 报告厅 */
    @NotNull(message = "请选择场地类型")
    @Min(value = 1, message = "场地类型不合法")
    @Max(value = 3, message = "场地类型不合法")
    private Integer type;

    @NotNull(message = "请输入可容纳人数")
    @Min(value = 1, message = "容量至少 1 人")
    @Max(value = 2000, message = "容量过大")
    private Integer capacity;

    /** 座位图行数，为空时按容量自动推算 */
    @Min(value = 1, message = "座位行数不合法")
    @Max(value = 60, message = "座位行数过多")
    private Integer gridRows;

    /** 座位图列数，为空时按容量自动推算 */
    @Min(value = 1, message = "座位列数不合法")
    @Max(value = 60, message = "座位列数过多")
    private Integer gridCols;

    @Size(max = 200, message = "设施描述不能超过 200 字")
    private String facilities;
}
