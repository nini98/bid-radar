package com.bidradar.analysis.dto.response;

import com.bidradar.analysis.domain.DocumentAnalysisStatus;

/** status와 isTruncated는 이 파일의 분석이 끝나기 전까지 null이다. */
public record AnalysisDocumentResponse(
        Long attachmentId,
        String fileName,
        DocumentAnalysisStatus status,
        String errorMessage,
        Boolean isTruncated
) {}
