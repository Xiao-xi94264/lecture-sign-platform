package com.lecturesignplatform.checkin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lecturesignplatform.common.context.UserContext;
import com.lecturesignplatform.common.result.PageVO;
import com.lecturesignplatform.checkin.dto.CheckinQueryDTO;
import com.lecturesignplatform.checkin.entity.CheckinRecord;
import com.lecturesignplatform.checkin.mapper.CheckinRecordMapper;
import com.lecturesignplatform.checkin.vo.CheckinRecordVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 签到核销业务（owner: lqk）。
 *
 * <p>本类先落地<b>只读签到记录列表</b>；自助签到、批量核销、听讲标记等写链路
 * 依赖报名域对外暴露的状态推进方法（REGISTERED→CHECKED_IN→ATTENDED），
 * 待报名域端口补齐后接入。本类不直连报名域 Mapper / 状态机，也不写报名表。</p>
 *
 * <p>学生昵称：签到表只存 {@code registration_id}，昵称需经报名/用户端口回填；
 * 该跨模块只读端口尚未就绪，列表 {@code userName} 暂留空。按 {@code userId} 过滤
 * 同样依赖报名端口把用户映射成报名单，当前先接收参数、不参与 SQL 过滤。</p>
 *
 * @author lqk
 */
@Service
@RequiredArgsConstructor
public class CheckinRecordService {

    private final CheckinRecordMapper checkinRecordMapper;

    /**
     * 签到记录分页，可按讲座过滤，按签到时间倒序。
     */
    public PageVO<CheckinRecordVO> page(CheckinQueryDTO query) {
        UserContext.getRequired();

        LambdaQueryWrapper<CheckinRecord> wrapper = Wrappers.<CheckinRecord>lambdaQuery()
                .eq(query.getLectureId() != null, CheckinRecord::getLectureId, query.getLectureId())
                .orderByDesc(CheckinRecord::getCheckinTime);
        // TODO(跨模块): query.getUserId() 经报名只读端口反查 registrationIds 后再过滤，端口就绪前不下推

        Page<CheckinRecord> page = checkinRecordMapper.selectPage(
                new Page<>(query.safePage(), query.safePageSize()), wrapper);

        List<CheckinRecordVO> records = new ArrayList<>(page.getRecords().size());
        for (CheckinRecord record : page.getRecords()) {
            records.add(toVO(record));
        }
        return PageVO.of(records, page.getTotal(), query.safePage(), query.safePageSize());
    }

    private CheckinRecordVO toVO(CheckinRecord record) {
        CheckinRecordVO vo = new CheckinRecordVO();
        vo.setId(record.getId());
        vo.setRegistrationId(record.getRegistrationId());
        vo.setLectureId(record.getLectureId());
        vo.setCheckinCode(record.getCheckinCode());
        vo.setCheckinTime(record.getCheckinTime());
        vo.setCheckinMethod(record.getCheckinMethod());
        vo.setOperatorId(record.getOperatorId());
        // 学生昵称待报名/用户只读端口补齐后回填，当前先置空
        vo.setUserName(null);
        return vo;
    }
}
