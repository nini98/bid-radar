package com.bidradar.analysis.repository;

import com.bidradar.analysis.domain.DocumentAnalysis;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DocumentAnalysisRepository extends JpaRepository<DocumentAnalysis, Long> {

    List<DocumentAnalysis> findByAnalysisJobId(Long analysisJobId);
}
