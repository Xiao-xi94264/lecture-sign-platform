package com.lecturesignplatform.venue.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lecturesignplatform.venue.entity.Venue;
import org.apache.ibatis.annotations.Mapper;

/**
 * 场地 Mapper。纯单表操作，全部走 MyBatis-Plus 条件构造器，不写 XML。
 */
@Mapper
public interface VenueMapper extends BaseMapper<Venue> {
}
