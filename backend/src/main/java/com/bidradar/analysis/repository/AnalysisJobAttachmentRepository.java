package com.bidradar.analysis.repository;

import com.bidradar.analysis.domain.AnalysisJobAttachment;
import com.bidradar.analysis.domain.AnalysisJobAttachmentId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AnalysisJobAttachmentRepository extends JpaRepository<AnalysisJobAttachment, AnalysisJobAttachmentId> {

    List<AnalysisJobAttachment> findByIdAnalysisJobIdOrderByPriority(Long analysisJobId);
}
