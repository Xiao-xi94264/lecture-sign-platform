package com.lecturesignplatform.lecture.controller;

import com.lecturesignplatform.common.result.Result;
import com.lecturesignplatform.lecture.dto.CategoryCreateDTO;
import com.lecturesignplatform.lecture.dto.CategoryUpdateDTO;
import com.lecturesignplatform.lecture.service.CategoryService;
import com.lecturesignplatform.lecture.vo.CategoryVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 讲座分类字典接口（owner: zjx）。
 *
 * <p>四个接口：列表（兼作筛选下拉）→ 新建 → 修改 → 删除。</p>
 *
 * <p><b>为什么不做"分类详情"接口：</b>分类只有 4 个字段，列表接口一次就返回全部 6 条，
 * 前端拿到后直接本地找，不需要再发一次请求。为一张个位数行数的字典表开详情接口，
 * 属于照着 REST 模板抄，不是按需要设计。</p>
 *
 * <p>权限：列表对所有登录用户开放（学生列表页要按分类筛选）；
 * 新建/修改/删除仅管理员，判定在 Service，抗住直连 API 的越权调用。</p>
 */
@Tag(name = "讲座分类管理", description = "分类字典的查询与维护，供讲座表单和列表筛选使用")
@RestController
@RequestMapping("/categories")
@RequiredArgsConstructor
public class CategoryController {

    private final CategoryService categoryService;

    @Operation(summary = "分类列表", description = "按 sortNo 升序返回全部分类，含各分类下的有效讲座数；登录即可访问")
    @GetMapping
    public Result<List<CategoryVO>> list() {
        return Result.ok(categoryService.list());
    }

    @Operation(summary = "新建分类", description = "仅管理员；code 唯一且创建后不可修改，重复返回 11007")
    @PostMapping
    public Result<CategoryVO> create(@Valid @RequestBody CategoryCreateDTO dto) {
        return Result.ok("创建成功", categoryService.create(dto));
    }

    @Operation(summary = "修改分类", description = "仅管理员；只能改名称与排序号，code 不可改；字段为 null 表示不修改")
    @PutMapping("/{id}")
    public Result<CategoryVO> update(
            @Parameter(description = "分类 ID") @PathVariable Long id,
            @Valid @RequestBody CategoryUpdateDTO dto) {
        return Result.ok("保存成功", categoryService.update(id, dto));
    }

    @Operation(summary = "删除分类", description = "仅管理员；逻辑删除，分类下仍有讲座时返回 11006")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@Parameter(description = "分类 ID") @PathVariable Long id) {
        categoryService.delete(id);
        return Result.ok("已删除", null);
    }
}
