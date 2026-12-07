package com.lecturesignplatform.lecture.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lecturesignplatform.lecture.entity.Lecture;

/**
 * {@code lecture} 的 Mapper。
 *
 * <p><b>没有手写 SQL，是刻意的。</b>列表查询的多条件组合（关键字、状态、时间区间、
 * 可见性）全部用 {@code LambdaQueryWrapper} 拼，理由是：</p>
 * <ul>
 *   <li>XML 里的 {@code <if test="...">} 与 Wrapper 能力重复，两套并存时改一个条件要想起来改两处；</li>
 *   <li>本项目不做跨域 JOIN。列表里要显示主办方姓名，走 {@code UserLookupPort} 批量查，
 *       而不是 {@code LEFT JOIN sys_user}——后者会让两个域的表结构互相锁死，谁改列名都要通知对方。</li>
 * </ul>
 *
 * <p>唯一需要的自定义查询是签到码查重，用 Wrapper 的 {@code count} 就能表达，
 * 不值得为它写一条 {@code @Select}。</p>
 */
public interface LectureMapper extends BaseMapper<Lecture> {
}
