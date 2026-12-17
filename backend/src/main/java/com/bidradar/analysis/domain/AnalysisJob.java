package com.bidradar.analysis.domain;

import com.bidradar.bid.domain.BidNotice;
import com.bidradar.common.domain.BaseEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * 분석 요청 1회를 나타낸다. Spring Boot가 PENDING으로 만들고, 이후 상태와 사용량은 AI Worker가 쓴다.
 */
@Getter
@Entity
@Table(name = "analysis_jobs")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AnalysisJob extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "bid_notice_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_analysis_jobs_bid_notice"))
    private BidNotice bidNotice;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private AnalysisJobStatus status;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "input_tokens")
    private Integer inputTokens;

    @Column(name = "output_tokens")
    private Integer outputTokens;

    @Column(name = "cost_usd", precision = 10, scale = 6)
    private BigDecimal costUsd;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    public static AnalysisJob create(BidNotice bidNotice) {
        AnalysisJob job = new AnalysisJob();
        job.bidNotice = bidNotice;
        job.status = AnalysisJobStatus.PENDING;
        return job;
    }
}
