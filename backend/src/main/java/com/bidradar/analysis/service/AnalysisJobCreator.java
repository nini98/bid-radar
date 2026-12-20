package com.bidradar.analysis.service;

import com.bidradar.analysis.domain.AnalysisJob;
import com.bidradar.analysis.domain.AnalysisJobAttachment;
import com.bidradar.analysis.domain.AnalysisJobStatus;
import com.bidradar.analysis.event.AnalysisRequestedEvent;
import com.bidradar.analysis.repository.AnalysisJobAttachmentRepository;
import com.bidradar.analysis.repository.AnalysisJobRepository;
import com.bidradar.bid.domain.BidAttachment;
import com.bidradar.bid.domain.BidNotice;
import com.bidradar.bid.repository.BidAttachmentRepository;
import com.bidradar.bid.repository.BidNoticeRepository;
import com.bidradar.common.exception.ApiException;
import com.bidradar.common.response.ResultCode;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.IntStream;

/** 분석 작업과 대상 파일을 한 트랜잭션으로 만든다. 동시 요청의 제약 위반은 호출자({@link AnalysisRequestService})가 처리한다. */
@Component
@RequiredArgsConstructor
public class AnalysisJobCreator {

    private final BidNoticeRepository bidNoticeRepository;
    private final BidAttachmentRepository bidAttachmentRepository;
    private final AnalysisTargetSelector analysisTargetSelector;
    private final AnalysisJobRepository analysisJobRepository;
    private final AnalysisJobAttachmentRepository analysisJobAttachmentRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public AnalysisJob create(Long bidNoticeId) {
        BidNotice notice = bidNoticeRepository.findById(bidNoticeId)
                .orElseThrow(() -> new ApiException(ResultCode.NOT_FOUND));
        List<BidAttachment> targets = analysisTargetSelector.select(
                bidAttachmentRepository.findByBidNoticeIdAndSupersededFalseOrderById(bidNoticeId));
        if (targets.isEmpty()) {
            throw new ApiException(ResultCode.ANALYSIS_NO_TARGET);
        }
        if (analysisJobRepository.existsByBidNoticeIdAndStatusIn(bidNoticeId, AnalysisJobStatus.ACTIVE)) {
            throw new ApiException(ResultCode.ANALYSIS_IN_PROGRESS);
        }

        AnalysisJob job = analysisJobRepository.save(AnalysisJob.create(notice));
        analysisJobAttachmentRepository.saveAll(IntStream.range(0, targets.size())
                .mapToObj(i -> AnalysisJobAttachment.create(job.getId(), targets.get(i).getId(), i + 1))
                .toList());
        eventPublisher.publishEvent(new AnalysisRequestedEvent(job.getId(), bidNoticeId));
        return job;
    }
}
