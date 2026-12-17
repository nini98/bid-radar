package com.bidradar.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

import java.nio.file.Path;
import java.time.Duration;

/**
 * @param storageRoot       첨부파일 저장 루트. DB에는 이 경로 기준 상대 경로만 저장한다
 * @param maxFileSize       이 크기를 넘는 파일은 받지 않는다
 * @param maxFilesPerNotice 공고 하나에서 분석할 최대 파일 수
 */
@ConfigurationProperties(prefix = "app.attachment")
public record AttachmentProperties(
        Path storageRoot,
        DataSize maxFileSize,
        int maxFilesPerNotice,
        Duration connectTimeout,
        Duration readTimeout
) {}
