package com.xule.text2sql.config;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.ClientHttpRequestFactorySettings;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Spring AI's DeepSeek blocking call is implemented with RestClient. This
 * customizer bounds the model HTTP call (connect/read timeout) so a hung model
 * request cannot occupy an application thread indefinitely.
 *
 * The DB query has its own, shorter timeout (5 seconds); both are configurable.
 */
@Configuration
public class LlmHttpTimeoutConfiguration {

    @Bean
    public RestClientCustomizer llmRestClientTimeoutCustomizer(
            @Value("${text2sql.llm.http-connect-timeout-ms:5000}") long connectTimeoutMs,
            @Value("${text2sql.llm.http-read-timeout-ms:30000}") long readTimeoutMs) {
        return builder -> {
            ClientHttpRequestFactorySettings settings = ClientHttpRequestFactorySettings.defaults()
                    .withConnectTimeout(Duration.ofMillis(Math.max(1, connectTimeoutMs)))
                    .withReadTimeout(Duration.ofMillis(Math.max(1, readTimeoutMs)));
            builder.requestFactory(ClientHttpRequestFactoryBuilder.detect().build(settings));
        };
    }
}
