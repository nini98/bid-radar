package com.bidradar.analysis.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Getter
@Embeddable
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AnalysisJobAttachmentId implements Serializable {

    @Column(name = "analysis_job_id", nullable = false)
    private Long analysisJobId;

    @Column(name = "bid_attachment_id", nullable = false)
    private Long bidAttachmentId;

    public AnalysisJobAttachmentId(Long analysisJobId, Long bidAttachmentId) {
        this.analysisJobId = analysisJobId;
        this.bidAttachmentId = bidAttachmentId;
    }
}
