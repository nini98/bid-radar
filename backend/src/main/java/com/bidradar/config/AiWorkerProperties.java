package com.bidradar.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * @param baseUrl        AI Worker 주소
 * @param connectTimeout 연결 대기 시간. 넘으면 AI Worker가 꺼진 것으로 본다
 * @param readTimeout    응답 대기 시간. AI Worker는 작업을 받기만 하고 바로 응답한다
 */
@ConfigurationProperties(prefix = "app.ai-worker")
public record AiWorkerProperties(
        String baseUrl,
        Duration connectTimeout,
        Duration readTimeout
) {}
