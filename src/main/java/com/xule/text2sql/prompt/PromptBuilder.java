package com.xule.text2sql.prompt;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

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

    public String buildUserPrompt(String question) {
        return "用户问题：\n" + question;
    }

    private static String readResource(String path) {
        try (InputStream in = new ClassPathResource(path).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).strip();
        } catch (IOException e) {
            throw new IllegalStateException("无法读取提示词资源: " + path, e);
        }
    }
}
