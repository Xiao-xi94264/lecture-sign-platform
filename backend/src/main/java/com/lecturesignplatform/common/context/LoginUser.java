package com.lecturesignplatform.common.context;

/**
 * 登录态快照。由 JWT 的 claims 还原，只放"每次请求都要用"的最小字段集。
 *
 * <p><b>为什么不直接放 {@code User} 实体：</b>拦截器每请求解一次 token，若回表查实体，
 * 等于每个接口多一次数据库往返。这里只保留鉴权与审计需要的信息，需要完整资料时
 * 由业务层按 {@link #id()} 单独查询。</p>
 *
 * <p>字段与 {@code JwtUtil} 写进 token 的 claim 一一对应，改字段必须同步改 claim 名。</p>
 *
 * @param id       {@code sys_user.id}
 * @param username 登录名，写日志用
 * @param roleCode 角色码，1 学生 / 2 主办方 / 3 管理员，对应 {@code Role} 枚举
 * @param realName 真实姓名，操作日志里比登录名可读
 */
public record LoginUser(Long id, String username, Integer roleCode, String realName) {
}
