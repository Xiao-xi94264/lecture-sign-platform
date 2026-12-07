package com.lecturesignplatform.registration.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lecturesignplatform.registration.entity.StatusLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 状态流转日志 Mapper。
 * <p>
 * 只有 RegistrationStateMachine 会往里写；页面上的"状态时间线"从这里读。
 *
 * @author lhg
 */
@Mapper
public interface StatusLogMapper extends BaseMapper<StatusLog> {
}