package com.bidradar.analysis.service;

import com.bidradar.bid.domain.BidAttachment;
import com.bidradar.bid.infra.AttachmentDownloadException;
import com.bidradar.bid.infra.AttachmentDownloader;
import com.bidradar.bid.repository.BidAttachmentRepository;
import com.bidradar.bid.service.BidAttachmentRecorder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 공고의 첨부파일 중 분석할 것을 골라 저장소에 준비한다.
 * 파일을 받는 동안 DB 커넥션을 잡지 않도록 이 클래스에는 트랜잭션을 걸지 않는다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AttachmentPreparationService {

    private final BidAttachmentRepository bidAttachmentRepository;
    private final AnalysisTargetSelector analysisTargetSelector;
    private final AttachmentDownloader attachmentDownloader;
    private final BidAttachmentRecorder bidAttachmentRecorder;

    public AttachmentPreparation prepare(Long bidNoticeId) {
        List<BidAttachment> targets = analysisTargetSelector.select(
                bidAttachmentRepository.findByBidNoticeIdOrderById(bidNoticeId));

        List<Long> ready = new ArrayList<>();
        List<Long> failed = new ArrayList<>();
        for (BidAttachment target : targets) {
            try {
                prepareFile(bidNoticeId, target);
                ready.add(target.getId());
            } catch (AttachmentDownloadException e) {
                log.warn("첨부파일 준비 실패: bidNoticeId={}, attachmentId={}", bidNoticeId, target.getId(), e);
                failed.add(target.getId());
            }
        }
        return new AttachmentPreparation(List.copyOf(ready), List.copyOf(failed));
    }

    private void prepareFile(Long bidNoticeId, BidAttachment target) {
        if (target.isDownloaded()) {
            // 저장 폴더를 옮기거나 지워 파일만 사라진 경우 같은 경로에 다시 받는다.
            if (!attachmentDownloader.exists(target.getStoragePath())) {
                attachmentDownloader.download(target.getDownloadUrl(), target.getStoragePath());
            }
            return;
        }

        DocumentFormat format = DocumentFormat.from(target.getFileName()).orElseThrow();
        String storagePath = bidNoticeId + "/" + target.getId() + "." + format.extension();
        long fileSize = attachmentDownloader.download(target.getDownloadUrl(), storagePath);
        bidAttachmentRecorder.recordDownloaded(target.getId(), storagePath, format.name(), fileSize);
    }
}
