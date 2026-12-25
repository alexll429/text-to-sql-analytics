package com.xule.text2sql.prompt;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import com.xule.text2sql.conversation.ConversationTurn;

@Component
public class PromptBuilder {

    private final String systemTemplate = readResource("prompts/system.txt");
    private final String metrics = readResource("prompts/metrics.txt");
    private final String fewShot = readResource("prompts/few-shot.txt");

    public String buildSystemPrompt(String schemaDescription) {
        return systemTemplate
                .replace("{{SCHEMA}}", schemaDescription)
                .replace("{{METRICS}}", metrics)
                .replace("{{FEW_SHOT}}", fewShot);
    }

    public String buildUserPrompt(String question, List<ConversationTurn> history) {
        if (history == null || history.isEmpty()) {
            return "用户问题：\n" + question;
        }
        StringBuilder prompt = new StringBuilder();
        prompt.append("以下是同一会话中最近的问答记录，仅作上下文参考；请针对当前问题重新生成完整 SQL：\n");
        for (ConversationTurn turn : history) {
            prompt.append("用户：").append(turn.question()).append("\n");
            prompt.append("已执行的 SQL：").append(turn.sql()).append("\n\n");
        }
        prompt.append("当前用户问题：\n").append(question);
        return prompt.toString();
    }

    public String buildCorrectionPrompt(String question, String failedSql, String errorMessage) {
        return "原问题：\n" + question
                + "\n\n上一次生成的 SQL：\n" + failedSql
                + "\n\n执行时 MySQL 返回的错误：\n" + errorMessage
                + "\n\n请修正 SQL 后只输出一条合法的 MySQL SELECT，不要输出解释或 Markdown 代码块。";
    }

    private static String readResource(String path) {
        try (InputStream in = new ClassPathResource(path).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).strip();
        } catch (IOException e) {
            throw new IllegalStateException("无法读取提示词资源: " + path, e);
        }
    }
}
