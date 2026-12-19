package com.bidradar.analysis.dto.response;

import com.bidradar.analysis.domain.AnalysisJobStatus;

public record AnalysisRequestResponse(Long jobId, AnalysisJobStatus status) {}
