package com.bidradar.analysis.domain;

import java.util.List;

public enum AnalysisJobStatus {
    PENDING,
    ANALYZING,
    COMPLETED,
    PARTIAL,
    FAILED;

    /** 아직 끝나지 않은 상태. 공고당 이 상태의 작업은 하나만 있을 수 있다 (uk_analysis_jobs_active_bid_notice). */
    public static final List<AnalysisJobStatus> ACTIVE = List.of(PENDING, ANALYZING);
}
