package com.xule.text2sql.ask;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AskRequest(
        @NotBlank(message = "问题不能为空")
        @Size(max = 500, message = "问题不能超过 500 个字符")
        String question,
        @Size(max = 64, message = "conversationId 不能超过 64 个字符")
        String conversationId) {
}
