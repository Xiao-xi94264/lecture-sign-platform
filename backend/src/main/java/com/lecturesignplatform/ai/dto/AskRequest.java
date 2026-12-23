package com.lecturesignplatform.ai.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 自然语言提问入参。
 *
 * <p>长度上限 200 字：这不是性能考虑，而是防止有人把整段 SQL 或超长文本塞进来，
 * 既拖慢解析，也让日志和安全审计变得没法看。真正的问题通常 20 字以内。</p>
 */
@Data
public class AskRequest {

    @NotBlank(message = "问题不能为空")
    @Size(max = 200, message = "问题请控制在 200 字以内")
    private String question;
}
