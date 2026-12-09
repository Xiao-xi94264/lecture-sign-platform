package com.lecturesignplatform.lecture.service;

import com.lecturesignplatform.lecture.dto.CategoryCreateDTO;
import com.lecturesignplatform.lecture.dto.CategoryUpdateDTO;
import com.lecturesignplatform.lecture.vo.CategoryVO;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 讲座分类字典服务（owner: zjx）。
 *
 * <p><b>为什么分类值得一套 CRUD：</b>它撑着两件事——列表页的筛选下拉、
 * 讲座表单的分类选择。没有接口的字典表在答辩时只能被问"这张表是不是为了凑数"。</p>
 *
 * <p>权限只有两档：查询对所有登录用户开放（学生要筛分类），
 * 增删改仅管理员（分类是全局口径，主办方各自加分类会让筛选器迅速膨胀成垃圾场）。</p>
 */
public interface CategoryService {

    /** 全部分类，按 sortNo 升序；带各分类下的有效讲座数 */
    List<CategoryVO> list();

    /** 新建分类，code 重复返回 11007 */
    CategoryVO create(CategoryCreateDTO dto);

    /** 修改分类的名称/排序，code 不可改 */
    CategoryVO update(Long id, CategoryUpdateDTO dto);

    /** 删除分类（逻辑删除），分类下仍有讲座时返回 11006 */
    void delete(Long id);

    /**
     * 批量取分类名称，供讲座列表补 {@code LectureVO.categoryName} 用。
     *
     * <p>做成批量而不是 {@code findName(id)}：一页 10 条讲座常有多个分类，单查会变成 N+1。</p>
     *
     * @param ids 分类 ID 集合，允许为空；空集合返回空 Map，不返回 null
     * @return {@code categoryId -> name}，已逻辑删除或查不到的 ID 不出现在结果里
     */
    Map<Long, String> findNames(Collection<Long> ids);
}
