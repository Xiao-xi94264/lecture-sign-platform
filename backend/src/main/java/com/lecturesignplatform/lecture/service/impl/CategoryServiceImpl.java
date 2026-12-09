package com.lecturesignplatform.lecture.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.lecturesignplatform.common.context.UserContext;
import com.lecturesignplatform.common.exception.BizException;
import com.lecturesignplatform.common.result.ResultCode;
import com.lecturesignplatform.lecture.dto.CategoryCreateDTO;
import com.lecturesignplatform.lecture.dto.CategoryUpdateDTO;
import com.lecturesignplatform.lecture.entity.Lecture;
import com.lecturesignplatform.lecture.entity.LectureCategory;
import com.lecturesignplatform.lecture.mapper.LectureCategoryMapper;
import com.lecturesignplatform.lecture.mapper.LectureMapper;
import com.lecturesignplatform.lecture.service.CategoryService;
import com.lecturesignplatform.lecture.vo.CategoryVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 讲座分类服务实现。
 *
 * <p><b>为什么这里直接注入 {@code LectureMapper}：</b>分类和讲座同属 lecture 域
 * （同一 owner、同一分片），属于域内协作，按 ADR-0002 不需要端口。
 * 若反过来让 {@code CategoryServiceImpl} 调 {@code LectureService}，
 * 而 {@code LectureServiceImpl} 又要调 {@code CategoryService} 补分类名，
 * 两个 Service 会形成构造器级循环依赖——所以这里只用 Mapper，不用 Service。</p>
 *
 * <p><b>删除为什么不用物理删除：</b>分类被逻辑删除后，历史讲座的 {@code category_id}
 * 仍指向它（外键还在），统计时按 id 分组不会丢行。真要物理删，外键的
 * {@code ON DELETE SET NULL} 会把讲座的分类悄悄清空，等于改数据而非删字典。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CategoryServiceImpl implements CategoryService {

    private final LectureCategoryMapper categoryMapper;
    private final LectureMapper lectureMapper;

    @Override
    public List<CategoryVO> list() {
        LambdaQueryWrapper<LectureCategory> wrapper = Wrappers.<LectureCategory>lambdaQuery()
                .orderByAsc(LectureCategory::getSortNo)
                .orderByAsc(LectureCategory::getId);
        List<LectureCategory> categories = categoryMapper.selectList(wrapper);
        if (categories.isEmpty()) {
            return List.of();
        }

        // 分类只有个位数，一次 GROUP BY 比"每个分类查一次 count"省事且更快。
        // 用 selectMaps 只取两列，避免把整行 Lecture 拉回来（description 是 TEXT）
        List<Map<String, Object>> grouped = lectureMapper.selectMaps(
                Wrappers.<Lecture>query()
                        .select("category_id AS categoryId", "COUNT(*) AS cnt")
                        .isNotNull("category_id")
                        .groupBy("category_id"));
        Map<Long, Long> counts = new HashMap<>(grouped.size());
        for (Map<String, Object> row : grouped) {
            Object id = row.get("categoryId");
            Object cnt = row.get("cnt");
            if (id instanceof Number n) {
                counts.put(n.longValue(), cnt instanceof Number c ? c.longValue() : 0L);
            }
        }

        return categories.stream().map(category -> {
            CategoryVO vo = CategoryVO.of(category);
            vo.setLectureCount(counts.getOrDefault(category.getId(), 0L));
            return vo;
        }).toList();
    }

    @Override
    public CategoryVO create(CategoryCreateDTO dto) {
        requireAdmin();

        String code = dto.getCode().trim().toUpperCase();
        Long duplicated = categoryMapper.selectCount(Wrappers.<LectureCategory>lambdaQuery()
                .eq(LectureCategory::getCode, code));
        if (duplicated != null && duplicated > 0) {
            throw new BizException(ResultCode.CATEGORY_CODE_DUPLICATE, "分类编码 " + code + " 已被使用");
        }

        LectureCategory category = new LectureCategory();
        category.setCode(code);
        category.setName(dto.getName().trim());
        category.setSortNo(dto.getSortNo() == null ? 0 : dto.getSortNo());
        categoryMapper.insert(category);

        log.info("新建讲座分类 id={} code={} name={} operator={}",
                category.getId(), code, category.getName(), UserContext.currentUserId());
        return CategoryVO.of(category);
    }

    @Override
    public CategoryVO update(Long id, CategoryUpdateDTO dto) {
        requireAdmin();
        LectureCategory exist = getExisting(id);

        if (!StringUtils.hasText(dto.getName()) && dto.getSortNo() == null) {
            return CategoryVO.of(exist);
        }

        LambdaUpdateWrapper<LectureCategory> update =
                Wrappers.<LectureCategory>lambdaUpdate().eq(LectureCategory::getId, id);
        if (StringUtils.hasText(dto.getName())) {
            update.set(LectureCategory::getName, dto.getName().trim());
        }
        if (dto.getSortNo() != null) {
            update.set(LectureCategory::getSortNo, dto.getSortNo());
        }
        // update(null, wrapper) 不触发 MetaObjectHandler.updateFill，手工补时间
        update.set(LectureCategory::getUpdateTime, LocalDateTime.now());
        categoryMapper.update(null, update);

        log.info("修改讲座分类 id={} operator={}", id, UserContext.currentUserId());
        return CategoryVO.of(categoryMapper.selectById(id));
    }

    @Override
    public void delete(Long id) {
        requireAdmin();
        getExisting(id);

        // 有讲座还在用就拒绝。虽然数据库侧 ON DELETE SET NULL 不会报错，
        // 但那等于"点删除把别人的讲座改了分类"，是无提示的数据变更。
        // 计数同样走逻辑删除过滤（deleted=0），已归档/已删除的讲座不算占用
        Long inUse = lectureMapper.selectCount(Wrappers.<Lecture>lambdaQuery()
                .eq(Lecture::getCategoryId, id));
        if (inUse != null && inUse > 0) {
            throw new BizException(ResultCode.CATEGORY_IN_USE,
                    "该分类下还有 " + inUse + " 场讲座，请先转移这些讲座的分类");
        }

        categoryMapper.deleteById(id);
        log.info("逻辑删除讲座分类 id={} operator={}", id, UserContext.currentUserId());
    }

    @Override
    public Map<Long, String> findNames(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return new HashMap<>(0);
        }
        List<Long> distinct = ids.stream().filter(Objects::nonNull).distinct().collect(Collectors.toList());
        if (distinct.isEmpty()) {
            return new HashMap<>(0);
        }
        List<LectureCategory> categories = categoryMapper.selectBatchIds(distinct);
        Map<Long, String> names = new HashMap<>(categories.size());
        for (LectureCategory category : categories) {
            names.put(category.getId(), category.getName());
        }
        return names;
    }

    // ==================== 内部辅助 ====================

    private LectureCategory getExisting(Long id) {
        LectureCategory category = id == null ? null : categoryMapper.selectById(id);
        if (category == null) {
            throw new BizException(ResultCode.CATEGORY_NOT_FOUND);
        }
        return category;
    }

    /**
     * 分类是全局口径，只让管理员改。
     *
     * <p>不提供"vip 分类""内部培训"这类角色级分类 —— 那属于权限模型，
     * 用分类去表达权限，筛选器会变成半个 ACL 表。</p>
     */
    private void requireAdmin() {
        if (!UserContext.isAdmin()) {
            throw new BizException(ResultCode.FORBIDDEN, "只有管理员可以维护讲座分类");
        }
    }
}
