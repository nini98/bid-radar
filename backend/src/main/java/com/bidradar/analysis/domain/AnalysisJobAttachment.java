package com.bidradar.analysis.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.domain.Persistable;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;

/**
 * 분석 작업 하나가 분석할 첨부파일과 그 우선순위. Spring Boot가 작업을 만들 때 함께 기록하고 AI Worker는 읽기만 한다.
 * V20에서 (작업, 첨부파일) 복합 키로 만든 표라 BaseEntity를 쓰지 않는다.
 */
@Getter
@Entity
@Table(name = "analysis_job_attachments")
@EntityListeners(AuditingEntityListener.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AnalysisJobAttachment implements Persistable<AnalysisJobAttachmentId> {

    @EmbeddedId
    private AnalysisJobAttachmentId id;

    /** 1이 가장 중요하다. 공고 결과의 요약은 성공한 문서 중 이 값이 가장 작은 문서에서 가져온다. */
    @Column(name = "priority", nullable = false)
    private Short priority;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static AnalysisJobAttachment create(Long analysisJobId, Long bidAttachmentId, int priority) {
        if (priority < 1) {
            throw new IllegalArgumentException("우선순위는 1부터 시작합니다: " + priority);
        }
        AnalysisJobAttachment target = new AnalysisJobAttachment();
        target.id = new AnalysisJobAttachmentId(analysisJobId, bidAttachmentId);
        target.priority = (short) priority;
        return target;
    }

    /** 키를 직접 정하는 엔티티라 save()가 merge(추가 SELECT)로 가지 않도록 저장 전이면 새 엔티티로 알린다. */
    @Override
    public boolean isNew() {
        return createdAt == null;
    }
}
