package com.bidradar.bid.service;

import com.bidradar.bid.domain.BidAttachment;
import com.bidradar.bid.repository.BidAttachmentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 다운로드(네트워크 I/O)를 트랜잭션 밖에서 하기 위해 결과 기록만 짧은 트랜잭션으로 분리한다. */
@Component
@RequiredArgsConstructor
public class BidAttachmentRecorder {

    private final BidAttachmentRepository bidAttachmentRepository;

    @Transactional
    public void recordDownloaded(Long attachmentId, String storagePath, String fileType, long fileSize) {
        BidAttachment attachment = bidAttachmentRepository.findById(attachmentId)
                .orElseThrow(() -> new IllegalStateException("첨부파일이 존재하지 않습니다: " + attachmentId));
        attachment.markAsDownloaded(storagePath, fileType, fileSize);
    }
}
