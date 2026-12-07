package com.lecturesignplatform.lecture.support;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.lecturesignplatform.lecture.entity.Lecture;
import com.lecturesignplatform.lecture.mapper.LectureMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;

/**
 * 签到码生成器。
 *
 * <p><b>为什么不能"随机生成后直接用"：</b>{@code lecture.sign_code} 只建了普通索引，
 * 没有唯一约束（定稿时刻意如此——重新发布可能重生成，设唯一键会在演示现场抛约束冲突）。
 * 约束由数据库兜不住，就必须由代码在生成时查一次重，否则两场讲座撞码，
 * 学生对着 A 讲座的码能签进 B 讲座，这是签到域最严重的错误类型。</p>
 *
 * <p><b>为什么是 8 位而不是直接用讲座 ID：</b>这个码要让学生手输或扫码，
 * 21 位的雪花 ID 没法念。8 位、去掉易混淆字符（0/O、1/I/L）之后，
 * 候选空间约 31^6 ≈ 8.9 亿，配合查重足够。</p>
 *
 * <p>生成失败（连续 5 次都撞）时不抛异常给用户，而是退化成"完整 ID 兜底"——
 * 撞码概率极低，真撞满 5 次说明环境异常，能发出一个一定唯一的码比拒绝发布更有价值。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SignCodeGenerator {

    /** 前缀，便于肉眼识别这是讲座签到码（LSP Sign） */
    private static final String PREFIX = "LS";

    /** 长度 6 的候选字符：去掉 0/O、1/I/L 这些手输时必然出错的字符 */
    private static final char[] ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ".toCharArray();

    /** 随机段长度 */
    private static final int RANDOM_LENGTH = 6;

    /** 查重失败后的尝试次数上限 */
    private static final int MAX_ATTEMPTS = 5;

    private final SecureRandom random = new SecureRandom();
    private final LectureMapper lectureMapper;

    /**
     * 为指定讲座生成唯一签到码。
     *
     * @param lectureId 讲座 ID，仅用于兜底方案
     * @return 形如 {@code LS7XK2M9} 的 8 位码
     */
    public String generate(Long lectureId) {
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            String candidate = PREFIX + randomPart();
            // 逻辑删除的讲座也参与查重：它们的签到码可能在历史记录里还被引用着
            Long exists = lectureMapper.selectCount(
                    Wrappers.<Lecture>lambdaQuery().eq(Lecture::getSignCode, candidate));
            if (exists == null || exists == 0) {
                return candidate;
            }
            log.warn("签到码撞码，重试第 {} 次 candidate={}", attempt + 1, candidate);
        }
        String fallback = PREFIX + lectureId;
        log.error("签到码连续 {} 次撞码，改用讲座 ID 兜底 code={}", MAX_ATTEMPTS, fallback);
        return fallback;
    }

    private String randomPart() {
        StringBuilder sb = new StringBuilder(RANDOM_LENGTH);
        for (int i = 0; i < RANDOM_LENGTH; i++) {
            sb.append(ALPHABET[random.nextInt(ALPHABET.length)]);
        }
        return sb.toString();
    }
}
