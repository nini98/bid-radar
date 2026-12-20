package com.bidradar.bid.service;

import com.bidradar.bid.domain.BidAttachment;
import com.bidradar.bid.domain.BidNotice;
import com.bidradar.bid.event.BidNoticeCollectedEvent;
import com.bidradar.bid.infra.dto.G2bNoticeItem;
import com.bidradar.bid.repository.BidAttachmentRepository;
import com.bidradar.bid.repository.BidNoticeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class BidNoticeProcessor {

    private final BidNoticeRepository bidNoticeRepository;
    private final BidAttachmentRepository bidAttachmentRepository;
    private final G2bNoticeMapper g2bNoticeMapper;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 새 공고면 저장하고, 이미 있는 공고면 참가가능지역만 채우거나 갱신한다.
     * 어느 쪽이든 적합도에 반영해야 하면 BidNoticeCollectedEvent를 발행해 다시 계산하게 한다.
     *
     * @param regionRestriction 참가 가능 지역. null은 받지 못함(기존 값 유지), 빈 문자열은 제한 없음
     */
    @Transactional
    public ProcessResult process(G2bNoticeItem item, String regionRestriction) {
        Optional<BidNotice> existing = bidNoticeRepository.findByExternalNoticeId(item.bidNtceNo());
        if (existing.isPresent()) {
            BidNotice notice = existing.get();
            if (!notice.updateRegionRestriction(regionRestriction)) return ProcessResult.SKIPPED;
            eventPublisher.publishEvent(new BidNoticeCollectedEvent(notice.getId()));
            return ProcessResult.UPDATED;
        }

        BidNotice notice = BidNotice.create(g2bNoticeMapper.toCommand(item));
        notice.updateRegionRestriction(regionRestriction);
        bidNoticeRepository.save(notice);

        List<BidAttachment> attachments = g2bNoticeMapper.toAttachments(item, notice);
        if (!attachments.isEmpty()) {
            bidAttachmentRepository.saveAll(attachments);
        }

        eventPublisher.publishEvent(new BidNoticeCollectedEvent(notice.getId()));
        return ProcessResult.SAVED;
    }

    public enum ProcessResult {
        /** 새 공고를 저장했다 */
        SAVED,
        /** 이미 있는 공고의 참가가능지역을 갱신했다 */
        UPDATED,
        /** 이미 있고 바뀐 것이 없다 */
        SKIPPED
    }
}
