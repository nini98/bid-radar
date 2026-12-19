package com.bidradar.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * @param staleAfter      요청 후 이 시간이 지나도 끝나지 않은 작업은 멈춘 것으로 보고 실패 처리한다.
 *                        Claude 재시도까지 다 쓴 정상 분석(최대 약 15분)보다 길어야 한다
 * @param cleanupInterval 멈춘 작업을 찾는 주기
 */
@ConfigurationProperties(prefix = "app.analysis")
public record AnalysisProperties(
        Duration staleAfter,
        Duration cleanupInterval
) {}
