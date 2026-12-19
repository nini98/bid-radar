package com.bidradar.analysis.dto.response;

import com.bidradar.analysis.domain.AnalysisJobStatus;

import java.time.Instant;
import java.util.List;

/** @param documents 이번 작업이 분석하는 파일 (우선순위 순) */
public record AnalysisJobResponse(
        Long jobId,
        AnalysisJobStatus status,
        String errorMessage,
        Instant requestedAt,
        Instant finishedAt,
        List<AnalysisDocumentResponse> documents
) {}
