package com.xule.text2sql.llm;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * M2 model adapter. It only calls the model when both:
 *   - DEEPSEEK_API_KEY is configured, and
 *   - DEEPSEEK_ENABLED=true (mapped to spring.ai.deepseek.chat.enabled).
 *
 * Keeping the real model disabled by default lets the project start and the
 * M2 pipeline can be tested with a mocked SqlGenerator.
 */
@Component
public class SpringAiSqlGenerator implements SqlGenerator {

    private final ObjectProvider<ChatClient.Builder> builderProvider;
    private final boolean enabled;
    private volatile ChatClient chatClient;

    public SpringAiSqlGenerator(ObjectProvider<ChatClient.Builder> builderProvider,
                                @Value("${spring.ai.deepseek.chat.enabled:false}") boolean enabled) {
        this.builderProvider = builderProvider;
        this.enabled = enabled;
    }

    @Override
    public GenerationResult generateSql(String systemPrompt, String userPrompt) {
        if (!enabled) {
            throw new LlmUnavailableException(
                    "大模型未启用。请设置 DEEPSEEK_API_KEY 和 DEEPSEEK_ENABLED=true 后重启应用。");
        }
        try {
            ChatClient client = getChatClient();
            ChatResponse response = client.prompt()
                    .system(systemPrompt)
                    .user(userPrompt)
                    .call()
                    .chatResponse();
            String content = response == null || response.getResult() == null
                    || response.getResult().getOutput() == null
                    ? null
                    : response.getResult().getOutput().getText();
            if (content == null || content.isBlank()) {
                throw new LlmGenerationException("大模型返回了空内容。");
            }
            int promptTokens = 0;
            int completionTokens = 0;
            int totalTokens = 0;
            if (response.getMetadata() != null && response.getMetadata().getUsage() != null) {
                Usage usage = response.getMetadata().getUsage();
                if (usage.getPromptTokens() != null) {
                    promptTokens = usage.getPromptTokens();
                }
                if (usage.getCompletionTokens() != null) {
                    completionTokens = usage.getCompletionTokens();
                }
                totalTokens = usage.getTotalTokens() == null
                        ? promptTokens + completionTokens
                        : usage.getTotalTokens();
            }
            return new GenerationResult(content, promptTokens, completionTokens, totalTokens);
        } catch (LlmUnavailableException | LlmGenerationException e) {
            throw e;
        } catch (Exception e) {
            throw new LlmGenerationException("调用大模型失败：" + e.getMessage(), e);
        }
    }

    private ChatClient getChatClient() {
        ChatClient local = chatClient;
        if (local != null) {
            return local;
        }
        synchronized (this) {
            local = chatClient;
            if (local == null) {
                ChatClient.Builder builder = builderProvider.getIfAvailable();
                if (builder == null) {
                    throw new LlmUnavailableException(
                            "未找到 Spring AI ChatClient，请检查 DEEPSEEK_API_KEY 与 spring.ai.deepseek 配置。");
                }
                local = builder.build();
                chatClient = local;
            }
            return local;
        }
    }
}
