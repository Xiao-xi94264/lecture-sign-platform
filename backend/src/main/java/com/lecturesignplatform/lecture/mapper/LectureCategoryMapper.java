package com.lecturesignplatform.lecture.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lecturesignplatform.lecture.entity.LectureCategory;

/**
 * {@code lecture_category} 的 Mapper。
 *
 * <p>没有手写 SQL：字典表只有 6 行，查询就是"按 sort_no 排序取全部"，
 * {@code LambdaQueryWrapper} 足够表达，也不需要分页。</p>
 */
public interface LectureCategoryMapper extends BaseMapper<LectureCategory> {
}
