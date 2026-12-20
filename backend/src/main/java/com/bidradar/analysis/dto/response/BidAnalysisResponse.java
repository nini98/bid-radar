package com.bidradar.analysis.dto.response;

import java.time.Instant;
import java.util.List;

/**
 * @param jobId       이 결과를 만든 작업. latestJob의 jobId와 다르면 최근 요청은 실패하고 이전 결과를 보여주는 중이다
 * @param sourceFiles 이 결과를 만든 작업이 읽은 파일 (우선순위 순). 변경공고로 교체된 이전 차수 첨부도 담는다
 */
public record BidAnalysisResponse(
        Long jobId,
        Instant analyzedAt,
        String summary,
        List<AnalysisItemResponse> qualificationRequirements,
        List<AnalysisItemResponse> requiredDocuments,
        List<AnalysisItemResponse> risks,
        List<AnalysisItemResponse> checklist,
        List<AnalysisSourceFileResponse> sourceFiles
) {}
