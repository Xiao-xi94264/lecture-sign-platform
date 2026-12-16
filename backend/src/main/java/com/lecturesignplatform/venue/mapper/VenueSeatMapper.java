package com.lecturesignplatform.venue.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lecturesignplatform.venue.entity.VenueSeat;
import org.apache.ibatis.annotations.Mapper;

/**
 * 座位 Mapper。批量生成座位时由 Service 循环 insert，
 * MyBatis-Plus 3.5.7 的 {@code ServiceImpl.saveBatch} 也能用，但这里座位量不大（最大 200），
 * 直接循环插入更简单，且能立刻暴露唯一键冲突。
 */
@Mapper
public interface VenueSeatMapper extends BaseMapper<VenueSeat> {
}
