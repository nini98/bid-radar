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
     * 새 공고면 저장하고, 이미 있는 공고면 참가 제한 정보(지역, 면허)만 채우거나 갱신한다.
     * 어느 쪽이든 적합도에 반영해야 하면 BidNoticeCollectedEvent를 한 번 발행해 다시 계산하게 한다.
     */
    @Transactional
    public ProcessResult process(G2bNoticeItem item, NoticeRestrictions restrictions) {
        Optional<BidNotice> existing = bidNoticeRepository.findByExternalNoticeId(item.bidNtceNo());
        if (existing.isPresent()) {
            BidNotice notice = existing.get();
            if (!applyRestrictions(notice, restrictions)) return ProcessResult.SKIPPED;
            eventPublisher.publishEvent(new BidNoticeCollectedEvent(notice.getId()));
            return ProcessResult.UPDATED;
        }

        BidNotice notice = BidNotice.create(g2bNoticeMapper.toCommand(item));
        applyRestrictions(notice, restrictions);
        bidNoticeRepository.save(notice);

        List<BidAttachment> attachments = g2bNoticeMapper.toAttachments(item, notice);
        if (!attachments.isEmpty()) {
            bidAttachmentRepository.saveAll(attachments);
        }

        eventPublisher.publishEvent(new BidNoticeCollectedEvent(notice.getId()));
        return ProcessResult.SAVED;
    }

    /** 둘 다 적용해야 하므로 단락 평가(||)를 쓰지 않는다 */
    private static boolean applyRestrictions(BidNotice notice, NoticeRestrictions restrictions) {
        boolean regionChanged = notice.updateRegionRestriction(restrictions.region());
        boolean licenseChanged = notice.updateLicenseRestrictions(restrictions.licenses());
        return regionChanged || licenseChanged;
    }

    public enum ProcessResult {
        /** 새 공고를 저장했다 */
        SAVED,
        /** 이미 있는 공고의 참가 제한 정보(지역, 면허)를 갱신했다 */
        UPDATED,
        /** 이미 있고 바뀐 것이 없다 */
        SKIPPED
    }
}
