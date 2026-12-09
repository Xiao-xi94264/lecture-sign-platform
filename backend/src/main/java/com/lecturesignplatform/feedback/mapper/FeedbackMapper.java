package com.lecturesignplatform.feedback.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lecturesignplatform.feedback.entity.Feedback;
import org.apache.ibatis.annotations.Mapper;

/**
 * 讲座评价 Mapper。单表 CRUD 由 MyBatis-Plus {@link BaseMapper} 提供；
 * 平均分、评分分布等聚合 SQL 放在 stats 域 Mapper 中。
 */
@Mapper
public interface FeedbackMapper extends BaseMapper<Feedback> {
}
