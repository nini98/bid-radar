package com.bidradar.bid.service;

import com.bidradar.bid.domain.BidAttachment;
import com.bidradar.bid.domain.BidNotice;
import com.bidradar.bid.event.BidNoticeCollectedEvent;
import com.bidradar.bid.infra.dto.G2bNoticeItem;
import com.bidradar.bid.repository.BidAttachmentRepository;
import com.bidradar.bid.repository.BidNoticeRepository;
import com.bidradar.bid.service.command.BidNoticeCreateCommand;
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
     * 받은 행의 차수를 저장된 차수와 비교해 처리한다.
     * <ul>
     *   <li>새 공고: 받은 차수로 저장한다 (취소공고면 취소 상태).</li>
     *   <li>더 큰 차수(변경·취소공고): 공고 내용과 참가 제한을 바꾸고, 새 차수에 첨부가 있으면 기존 첨부를 이전 차수로 돌린 뒤 새 첨부를 저장한다.</li>
     *   <li>같은 차수: 참가 제한(지역, 면허)을 채우거나 갱신하고 비어 있는 분류명을 채운다.</li>
     *   <li>더 작은 차수: 아무것도 바꾸지 않는다. 지난 날짜를 다시 수집해도 이전 차수 내용이 되살아나지 않는다.</li>
     * </ul>
     * 적합도에 반영해야 하면 BidNoticeCollectedEvent를 한 번 발행한다. 취소된 공고는 목록에 나오지 않으므로 발행하지 않는다.
     */
    @Transactional
    public ProcessResult process(G2bNoticeItem item, NoticeRestrictions restrictions) {
        return process(item, restrictions, item);
    }

    /**
     * @param attachmentSource 첨부를 가져올 행. 같은 날 최신 차수가 첨부 없이 오면 앞선 차수의 첨부를 쓰도록
     *                         수집에서 그날 첨부가 있는 가장 큰 차수의 행을 넘긴다. 저장된 차수보다 큰 차수일 때만 쓴다
     */
    @Transactional
    public ProcessResult process(G2bNoticeItem item, NoticeRestrictions restrictions, G2bNoticeItem attachmentSource) {
        BidNoticeCreateCommand command = g2bNoticeMapper.toCommand(item);
        Optional<BidNotice> existing = bidNoticeRepository.findByExternalNoticeId(item.bidNtceNo());
        if (existing.isEmpty()) {
            BidNotice notice = BidNotice.create(command);
            applyRestrictions(notice, restrictions);
            bidNoticeRepository.save(notice);
            saveAttachments(attachmentSource, notice);
            publishUnlessCanceled(notice);
            return ProcessResult.SAVED;
        }

        BidNotice notice = existing.get();
        int storedOrder = notice.getNoticeOrder();
        if (command.noticeOrder() < storedOrder) return ProcessResult.SKIPPED;
        if (command.noticeOrder() > storedOrder) {
            notice.revise(command);
            applyRestrictions(notice, restrictions);
            boolean newerAttachments = G2bNoticeMapper.parseOrder(attachmentSource.bidNtceOrd()) > storedOrder;
            replaceAttachments(newerAttachments ? attachmentSource : item, notice);
            publishUnlessCanceled(notice);
            return ProcessResult.REVISED;
        }

        boolean restrictionsChanged = applyRestrictions(notice, restrictions);
        boolean summaryFilled = notice.fillQualificationSummary(command.qualificationSummary());
        if (!restrictionsChanged && !summaryFilled) return ProcessResult.SKIPPED;
        publishUnlessCanceled(notice);
        return ProcessResult.UPDATED;
    }

    /**
     * 받은 첨부가 있으면 기존 첨부를 이전 차수로 돌리고 새 첨부를 저장한다. 첨부 없이 온 변경공고(실측 192건 중 8건)와
     * 취소공고는 기존 첨부를 그대로 둔다. 첨부 목록이 비면 내용을 확인할 파일이 없어진다.
     */
    private void replaceAttachments(G2bNoticeItem item, BidNotice notice) {
        List<BidAttachment> attachments = g2bNoticeMapper.toAttachments(item, notice);
        if (attachments.isEmpty()) return;
        bidAttachmentRepository.findByBidNoticeIdAndSupersededFalseOrderById(notice.getId())
                .forEach(BidAttachment::supersede);
        bidAttachmentRepository.saveAll(attachments);
    }

    private void saveAttachments(G2bNoticeItem item, BidNotice notice) {
        List<BidAttachment> attachments = g2bNoticeMapper.toAttachments(item, notice);
        if (!attachments.isEmpty()) {
            bidAttachmentRepository.saveAll(attachments);
        }
    }

    private void publishUnlessCanceled(BidNotice notice) {
        if (notice.isCanceled()) return;
        eventPublisher.publishEvent(new BidNoticeCollectedEvent(notice.getId()));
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
        /** 더 큰 차수(변경·취소공고)를 받아 공고 내용을 바꿨다 */
        REVISED,
        /** 같은 차수에서 참가 제한 정보(지역, 면허)를 갱신했거나 비어 있던 분류명을 채웠다 */
        UPDATED,
        /** 이미 있고 바뀐 것이 없거나, 저장된 것보다 작은 차수다 */
        SKIPPED
    }
}
