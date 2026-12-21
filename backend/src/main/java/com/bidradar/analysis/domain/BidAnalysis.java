package com.bidradar.analysis.domain;

import com.bidradar.bid.domain.BidNotice;
import com.bidradar.common.domain.BaseEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/**
 * 공고 단위로 정리한 최신 성공 결과. AI Worker만 쓰므로 Spring Boot에서는 읽기 전용이다.
 */
@Getter
@Entity
@Immutable
@Table(
        name = "bid_analyses",
        uniqueConstraints = @UniqueConstraint(name = "uk_bid_analyses_bid_notice", columnNames = "bid_notice_id")
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BidAnalysis extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "bid_notice_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_bid_analyses_bid_notice"))
    private BidNotice bidNotice;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "analysis_job_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_bid_analyses_analysis_job"))
    private AnalysisJob analysisJob;

    /** 화면 구성대로 정리한 결과(JSON). null이면 V27 이전 방식 결과라 화면에 보여주지 않는다. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "report", columnDefinition = "jsonb")
    private String report;

    @Column(name = "analyzed_at", nullable = false)
    private Instant analyzedAt;
}
