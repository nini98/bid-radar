package com.bidradar.bid.repository;

import com.bidradar.bid.domain.BidAttachment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BidAttachmentRepository extends JpaRepository<BidAttachment, Long> {
    /** 이전 차수 첨부까지 모두. 이전 분석 결과가 참조한 첨부를 찾을 때 쓴다 */
    List<BidAttachment> findByBidNoticeIdOrderById(Long bidNoticeId);

    /** 현재 차수 첨부만. 상세 화면 첨부 목록과 분석 대상에 쓴다 */
    List<BidAttachment> findByBidNoticeIdAndSupersededFalseOrderById(Long bidNoticeId);
}
