package com.bidradar.analysis.service;

import com.bidradar.analysis.domain.AnalysisJobAttachment;
import com.bidradar.analysis.domain.AnalysisJobFailure;
import com.bidradar.analysis.infra.AiWorkerClient;
import com.bidradar.analysis.infra.AiWorkerUnavailableException;
import com.bidradar.analysis.repository.AnalysisJobAttachmentRepository;
import com.bidradar.bid.domain.BidAttachment;
import com.bidradar.bid.repository.BidAttachmentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 분석 스레드에서 작업 하나를 AI Worker에 넘기기까지를 처리한다. 다운로드와 HTTP 호출이 있어 트랜잭션을 잡지 않는다.
 * 실패하면 작업을 실패로 정리하고, 예외는 밖으로 던지지 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AnalysisJobRunner {

    private final AnalysisJobAttachmentRepository analysisJobAttachmentRepository;
    private final BidAttachmentRepository bidAttachmentRepository;
    private final AttachmentPreparationService attachmentPreparationService;
    private final AiWorkerClient aiWorkerClient;
    private final AnalysisJobFailureRecorder analysisJobFailureRecorder;

    public void run(Long analysisJobId, Long bidNoticeId) {
        try {
            AttachmentPreparation preparation = attachmentPreparationService.prepare(bidNoticeId, loadTargets(analysisJobId));
            // 받지 못한 파일이 있어도 AI Worker에 넘긴다. 그 파일은 AI Worker가 문서 실패로 기록한다.
            log.info("분석 파일 준비 완료: analysisJobId={}, ready={}, failed={}",
                    analysisJobId, preparation.readyAttachmentIds(), preparation.failedAttachmentIds());
            if (!aiWorkerClient.requestAnalysis(analysisJobId)) {
                log.warn("AI Worker가 대기 중이 아닌 작업이라 받지 않음: analysisJobId={}", analysisJobId);
            }
        } catch (AiWorkerUnavailableException e) {
            log.warn("AI Worker에 분석을 맡기지 못함: analysisJobId={}", analysisJobId, e);
            fail(analysisJobId, AnalysisJobFailure.AI_WORKER_UNAVAILABLE);
        } catch (Exception e) {
            log.error("분석 준비 중 오류: analysisJobId={}", analysisJobId, e);
            fail(analysisJobId, AnalysisJobFailure.PREPARATION_FAILED);
        }
    }

    private List<BidAttachment> loadTargets(Long analysisJobId) {
        List<AnalysisJobAttachment> targets = analysisJobAttachmentRepository.findByIdAnalysisJobIdOrderByPriority(analysisJobId);
        Map<Long, BidAttachment> attachments = bidAttachmentRepository
                .findAllById(targets.stream().map(t -> t.getId().getBidAttachmentId()).toList())
                .stream()
                .collect(Collectors.toMap(BidAttachment::getId, Function.identity()));
        return targets.stream().map(t -> attachments.get(t.getId().getBidAttachmentId())).toList();
    }

    private void fail(Long analysisJobId, AnalysisJobFailure failure) {
        try {
            analysisJobFailureRecorder.failIfPending(analysisJobId, failure);
        } catch (Exception e) {
            // 여기서도 실패하면 멈춘 작업 정리(AnalysisJobCleanupScheduler)가 나중에 실패로 바꾼다.
            log.error("분석 실패 기록도 실패: analysisJobId={}, reason={}", analysisJobId, failure, e);
        }
    }
}
