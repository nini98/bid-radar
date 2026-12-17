package com.bidradar.analysis.service;

import java.util.Locale;
import java.util.Optional;

/**
 * 분석할 수 있는 파일 형식. 같은 문서가 여러 형식으로 올라오면 먼저 선언된 형식을 고른다.
 * 실제 파일 50쌍을 비교했을 때 형식별 추출 내용이 거의 같아 PDF를 우선한다 (EPIC-03-text-extraction).
 */
enum DocumentFormat {
    PDF,
    HWPX,
    HWP;

    static Optional<DocumentFormat> from(String fileName) {
        String lower = fileName.strip().toLowerCase(Locale.ROOT);
        for (DocumentFormat format : values()) {
            if (lower.endsWith("." + format.extension())) {
                return Optional.of(format);
            }
        }
        return Optional.empty();
    }

    String extension() {
        return name().toLowerCase(Locale.ROOT);
    }
}
