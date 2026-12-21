package com.bidradar.analysis.domain;

import com.bidradar.bid.domain.BidAttachment;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

import java.time.Instant;

/**
 * 첨부파일 하나를 읽은 결과(성공·실패, 잘림 여부). 분석 내용은 {@link BidAnalysis}에 있다. AI Worker만 쓰므로 Spring Boot에서는 읽기 전용이다.
 */
@Getter
@Entity
@Immutable
@Table(
        name = "document_analyses",
        uniqueConstraints = @UniqueConstraint(name = "uk_document_analyses_job_attachment",
                columnNames = {"analysis_job_id", "bid_attachment_id"})
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DocumentAnalysis {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "analysis_job_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_document_analyses_analysis_job"))
    private AnalysisJob analysisJob;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "bid_attachment_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_document_analyses_bid_attachment"))
    private BidAttachment bidAttachment;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private DocumentAnalysisStatus status;

    @Column(name = "is_truncated", nullable = false)
    private boolean isTruncated;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
