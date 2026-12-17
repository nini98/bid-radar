package com.bidradar.analysis.domain;

import com.bidradar.bid.domain.BidAttachment;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/**
 * 첨부파일 하나의 분석 결과. AI Worker만 쓰므로 Spring Boot에서는 읽기 전용이다.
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

    @Column(name = "summary", columnDefinition = "TEXT")
    private String summary;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "qualification_requirements", columnDefinition = "jsonb")
    private String qualificationRequirements;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "required_documents", columnDefinition = "jsonb")
    private String requiredDocuments;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "risks", columnDefinition = "jsonb")
    private String risks;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "checklist", columnDefinition = "jsonb")
    private String checklist;

    @Column(name = "is_truncated", nullable = false)
    private boolean isTruncated;

    @Column(name = "model", length = 100)
    private String model;

    @Column(name = "prompt_version", length = 20)
    private String promptVersion;

    @Column(name = "raw_response", columnDefinition = "TEXT")
    private String rawResponse;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
