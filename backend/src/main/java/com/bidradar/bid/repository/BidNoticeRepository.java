package com.bidradar.bid.repository;

import com.bidradar.bid.domain.BidNotice;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface BidNoticeRepository extends JpaRepository<BidNotice, Long>, BidNoticeRepositoryCustom {
    boolean existsByExternalNoticeId(String externalNoticeId);

    Optional<BidNotice> findByExternalNoticeId(String externalNoticeId);

    List<BidNotice> findByExternalNoticeIdIn(Collection<String> externalNoticeIds);
}
