package com.lecturesignplatform.checkin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lecturesignplatform.checkin.entity.CheckinRecord;
import org.apache.ibatis.annotations.Mapper;

/**
 * 签到核销记录 Mapper。
 *
 * <p>单表 CRUD 由 MyBatis-Plus {@link BaseMapper} 提供；跨表统计聚合 SQL
 * 写在 stats 域的 Mapper 中，本接口不直接查 registration / lecture 表。</p>
 */
@Mapper
public interface CheckinRecordMapper extends BaseMapper<CheckinRecord> {
}
