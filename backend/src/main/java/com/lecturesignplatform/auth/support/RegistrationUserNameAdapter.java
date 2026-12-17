package com.lecturesignplatform.auth.support;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.lecturesignplatform.auth.entity.User;
import com.lecturesignplatform.auth.mapper.UserMapper;
import com.lecturesignplatform.registration.support.UserNamePort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 报名域端口 {@link UserNamePort} 在 auth 域的实现。
 *
 * <p>和 {@link UserLookupAdapter}（lecture 域声明的同名能力）实现是同一份逻辑，
 * 但<b>各实现各的接口</b>：如果让 registration 直接实现 lecture 的 {@code UserLookupPort}，
 * registration 就要 import lecture 的类，依赖方向就乱了。多一个 30 行的适配器换两个域互不引用，值得。</p>
 *
 * <p>不判断权限、不脱敏：只被服务端内部调用，不直接暴露为 HTTP 接口。</p>
 */
@Component
@RequiredArgsConstructor
public class RegistrationUserNameAdapter implements UserNamePort {

    private final UserMapper userMapper;

    @Override
    public Map<Long, String> findRealNames(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        List<User> users = userMapper.selectList(Wrappers.<User>lambdaQuery()
                .select(User::getId, User::getRealName)
                .in(User::getId, userIds));
        Map<Long, String> result = new HashMap<>(users.size());
        for (User user : users) {
            if (user.getRealName() != null) {
                result.put(user.getId(), user.getRealName());
            }
        }
        return result;
    }
}