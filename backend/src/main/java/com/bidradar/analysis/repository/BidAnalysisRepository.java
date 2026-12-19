package com.bidradar.analysis.repository;

import com.bidradar.analysis.domain.BidAnalysis;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface BidAnalysisRepository extends JpaRepository<BidAnalysis, Long> {

    Optional<BidAnalysis> findByBidNoticeId(Long bidNoticeId);
}
