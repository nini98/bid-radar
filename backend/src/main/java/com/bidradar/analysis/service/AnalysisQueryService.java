package com.bidradar.analysis.service;

import com.bidradar.analysis.domain.AnalysisJob;
import com.bidradar.analysis.domain.BidAnalysis;
import com.bidradar.analysis.domain.DocumentAnalysis;
import com.bidradar.analysis.dto.response.AnalysisDetailResponse;
import com.bidradar.analysis.dto.response.AnalysisJobResponse;
import com.bidradar.analysis.dto.response.BidAnalysisResponse;
import com.bidradar.analysis.repository.AnalysisJobAttachmentRepository;
import com.bidradar.analysis.repository.AnalysisJobRepository;
import com.bidradar.analysis.repository.BidAnalysisRepository;
import com.bidradar.analysis.repository.DocumentAnalysisRepository;
import com.bidradar.bid.domain.BidAttachment;
import com.bidradar.bid.repository.BidAttachmentRepository;
import com.bidradar.bid.repository.BidNoticeRepository;
import com.bidradar.common.exception.ApiException;
import com.bidradar.common.response.ResultCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AnalysisQueryService {

    private final BidNoticeRepository bidNoticeRepository;
    private final BidAttachmentRepository bidAttachmentRepository;
    private final AnalysisTargetSelector analysisTargetSelector;
    private final AnalysisJobRepository analysisJobRepository;
    private final AnalysisJobAttachmentRepository analysisJobAttachmentRepository;
    private final DocumentAnalysisRepository documentAnalysisRepository;
    private final BidAnalysisRepository bidAnalysisRepository;
    private final AnalysisMapper analysisMapper;

    @Transactional(readOnly = true)
    public AnalysisDetailResponse get(Long bidNoticeId) {
        if (!bidNoticeRepository.existsById(bidNoticeId)) {
            throw new ApiException(ResultCode.NOT_FOUND);
        }
        // 이전 분석이 참조한 첨부를 찾으려면 이전 차수 첨부까지 읽어야 한다. 분석 가능 여부는 현재 차수 첨부만 본다
        List<BidAttachment> attachments = bidAttachmentRepository.findByBidNoticeIdOrderById(bidNoticeId);
        boolean analyzable = !analysisTargetSelector.select(attachments.stream()
                .filter(attachment -> !attachment.isSuperseded())
                .toList()).isEmpty();

        Map<Long, BidAttachment> attachmentsById = attachments.stream()
                .collect(Collectors.toMap(BidAttachment::getId, Function.identity()));

        AnalysisJobResponse latestJob = analysisJobRepository.findTopByBidNoticeIdOrderByIdDesc(bidNoticeId)
                .map(job -> toJobResponse(job, attachmentsById))
                .orElse(null);
        // 결과의 출처 이름은 결과를 만든 작업이 읽은 파일에서 찾는다. 최근 작업이 실패하면 그 작업의 파일과 다를 수 있다
        BidAnalysis analysis = bidAnalysisRepository.findByBidNoticeId(bidNoticeId).orElse(null);
        // report가 없으면 예전 방식 결과다. 새 화면에 맞지 않아 내리지 않고, 있다는 사실만 알린다
        boolean hasOutdatedResult = analysis != null && analysis.getReport() == null;
        BidAnalysisResponse result = analysis == null || hasOutdatedResult
                ? null
                : toResultResponse(analysis, attachmentsById);
        return new AnalysisDetailResponse(analyzable, latestJob, result, hasOutdatedResult);
    }

    private AnalysisJobResponse toJobResponse(AnalysisJob job, Map<Long, BidAttachment> attachmentsById) {
        return analysisMapper.toJobResponse(job,
                analysisJobAttachmentRepository.findByIdAnalysisJobIdOrderByPriority(job.getId()),
                attachmentsById, findDocuments(job.getId()));
    }

    private BidAnalysisResponse toResultResponse(BidAnalysis analysis, Map<Long, BidAttachment> attachmentsById) {
        Long jobId = analysis.getAnalysisJob().getId();
        return analysisMapper.toResultResponse(analysis,
                analysisJobAttachmentRepository.findByIdAnalysisJobIdOrderByPriority(jobId),
                attachmentsById, findDocuments(jobId));
    }

    private Map<Long, DocumentAnalysis> findDocuments(Long jobId) {
        return documentAnalysisRepository.findByAnalysisJobId(jobId).stream()
                .collect(Collectors.toMap(document -> document.getBidAttachment().getId(), Function.identity()));
    }
}
