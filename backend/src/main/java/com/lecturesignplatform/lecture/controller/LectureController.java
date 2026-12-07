package com.lecturesignplatform.lecture.controller;

import com.lecturesignplatform.common.result.PageVO;
import com.lecturesignplatform.common.result.Result;
import com.lecturesignplatform.lecture.dto.LectureCreateDTO;
import com.lecturesignplatform.lecture.dto.LectureQuery;
import com.lecturesignplatform.lecture.dto.LectureStatusDTO;
import com.lecturesignplatform.lecture.dto.LectureUpdateDTO;
import com.lecturesignplatform.lecture.service.LectureService;
import com.lecturesignplatform.lecture.vo.LectureVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 讲座发布与管理接口（owner: zjx）。
 *
 * <p>六个接口覆盖讲座全生命周期：列表 → 详情 → 新建 → 修改 → 状态流转 → 删除。
 * 全部需要登录（不在 {@code WebMvcConfig} 白名单里），权限细粒度判定在 Service。</p>
 *
 * <p><b>状态流转统一走 {@code PATCH /lectures/{id}/status}</b>，
 * 不给"发布/截止/开始/结束/归档"各开一个接口，理由见 {@code LectureStatusDTO} 注释。</p>
 */
@Tag(name = "讲座发布与管理", description = "讲座的增删改查与状态流转")
@RestController
@RequestMapping("/lectures")
@RequiredArgsConstructor
public class LectureController {

    private final LectureService lectureService;

    @Operation(summary = "讲座分页列表",
            description = "学生只能看到已发布及以后的讲座；主办方额外能看到自己创建的草稿；管理员看全部")
    @GetMapping
    public Result<PageVO<LectureVO>> page(@Valid LectureQuery query) {
        return Result.ok(lectureService.page(query));
    }

    @Operation(summary = "讲座详情", description = "草稿对非本人返回 11001（不暴露存在性）；签到码仅本人与管理员可见")
    @GetMapping("/{id}")
    public Result<LectureVO> detail(
            @Parameter(description = "讲座 ID") @PathVariable Long id) {
        return Result.ok(lectureService.detail(id));
    }

    @Operation(summary = "新建讲座", description = "仅主办方与管理员；创建后为草稿状态，需另行发布")
    @PostMapping
    public Result<LectureVO> create(@Valid @RequestBody LectureCreateDTO dto) {
        return Result.ok("创建成功，当前为草稿状态", lectureService.create(dto));
    }

    @Operation(summary = "修改讲座信息", description = "仅草稿与已发布可改；字段为 null 表示不修改")
    @PutMapping("/{id}")
    public Result<LectureVO> update(
            @Parameter(description = "讲座 ID") @PathVariable Long id,
            @Valid @RequestBody LectureUpdateDTO dto) {
        return Result.ok("保存成功", lectureService.update(id, dto));
    }

    @Operation(summary = "讲座状态流转",
            description = "合法流转见状态机：草稿→已发布→(已截止|进行中)→已结束→已归档；发布时自动生成签到码")
    @PatchMapping("/{id}/status")
    public Result<LectureVO> changeStatus(
            @Parameter(description = "讲座 ID") @PathVariable Long id,
            @Valid @RequestBody LectureStatusDTO dto) {
        return Result.ok(lectureService.changeStatus(id, dto.getStatus()));
    }

    @Operation(summary = "删除讲座", description = "仅草稿可删（逻辑删除）；已发布及之后的状态请走归档")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@Parameter(description = "讲座 ID") @PathVariable Long id) {
        lectureService.delete(id);
        return Result.ok("已删除", null);
    }
}
