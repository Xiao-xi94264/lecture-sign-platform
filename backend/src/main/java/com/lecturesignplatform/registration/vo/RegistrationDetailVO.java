package com.lecturesignplatform.registration.vo;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;

/**
 * 报名单详情：列表项 + 状态时间线 + 当前身份下允许的操作。
 * <p>
 * {@code allowedActions} 由后端状态机算出来，前端据此决定按钮显隐 ——
 * 这样"哪些状态能取消/能转正"只有一处定义，前端不会各写一套 if。
 *
 * @author lhg
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class RegistrationDetailVO extends RegistrationVO {

    /** 状态流转时间线，按时间正序 */
    private List<StatusLogVO> logs;

    /** 当前登录人可执行的动作：CANCEL / APPROVE / PROMOTE / MARK_NO_SHOW */
    private List<String> allowedActions;
}