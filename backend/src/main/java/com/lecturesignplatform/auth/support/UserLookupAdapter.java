package com.lecturesignplatform.auth.support;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.lecturesignplatform.auth.entity.User;
import com.lecturesignplatform.auth.mapper.UserMapper;
import com.lecturesignplatform.lecture.port.UserLookupPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * {@link UserLookupPort} 的 auth 域实现。
 *
 * <p>把"跨域查用户姓名"这件事收在一个类的三个方法里，将来换成缓存或远程调用
 * 只改这里，lecture 域一行都不用动。</p>
 *
 * <p>注意这里<b>不判断权限、不做脱敏</b>：它只被服务端内部调用，永远不会直接暴露成
 * HTTP 接口。若将来要跨进程调用，得先在这里加鉴权，而不是在调用方加。</p>
 */
@Component
@RequiredArgsConstructor
public class UserLookupAdapter implements UserLookupPort {

    private final UserMapper userMapper;

    @Override
    public Map<Long, String> findRealNames(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            // 返回空 Map 而不是 null：调用方可以无脑 putAll，不必先判空
            return Map.of();
        }
        List<User> users = userMapper.selectList(Wrappers.<User>lambdaQuery()
                .select(User::getId, User::getRealName)
                .in(User::getId, userIds));
        Map<Long, String> result = new HashMap<>(users.size());
        for (User user : users) {
            result.put(user.getId(), user.getRealName());
        }
        return result;
    }
}
