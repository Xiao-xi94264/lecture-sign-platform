package com.lecturesignplatform.lecture.service;

import com.lecturesignplatform.common.result.PageVO;
import com.lecturesignplatform.lecture.dto.LectureCreateDTO;
import com.lecturesignplatform.lecture.dto.LectureQuery;
import com.lecturesignplatform.lecture.dto.LectureUpdateDTO;
import com.lecturesignplatform.lecture.vo.LectureVO;

/**
 * 讲座发布与管理服务（owner: zjx）。
 *
 * <p>权限模型：</p>
 * <ul>
 *   <li>浏览：所有登录用户。学生只能看到"已发布及之后"的讲座，看不到别人的草稿</li>
 *   <li>新建 / 修改 / 流转 / 删除：主办方与管理员；主办方只能动自己创建的，管理员不受限</li>
 * </ul>
 *
 * <p>所有方法都把"当前用户"从 {@code UserContext} 取，不接受前端传入的操作人 ID——
 * 后者等于把越权入口直接开在参数里。</p>
 */
public interface LectureService {

    /** 分页列表，按当前用户角色过滤可见范围 */
    PageVO<LectureVO> page(LectureQuery query);

    /** 讲座详情，不可见时按"不存在"处理，不暴露存在性 */
    LectureVO detail(Long id);

    /** 新建讲座，落库为草稿状态 */
    LectureVO create(LectureCreateDTO dto);

    /** 修改讲座基本信息，仅草稿与已发布可改 */
    LectureVO update(Long id, LectureUpdateDTO dto);

    /** 状态流转，合法性由状态机判定；发布时生成签到码 */
    LectureVO changeStatus(Long id, Integer targetStatus);

    /** 删除讲座，仅草稿可删（逻辑删除） */
    void delete(Long id);
}
