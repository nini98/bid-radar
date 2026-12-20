package com.bidradar.analysis.service;

import com.bidradar.analysis.domain.AnalysisJob;
import com.bidradar.analysis.domain.AnalysisJobAttachment;
import com.bidradar.analysis.domain.BidAnalysis;
import com.bidradar.analysis.domain.DocumentAnalysis;
import com.bidradar.analysis.dto.response.AnalysisDocumentResponse;
import com.bidradar.analysis.dto.response.AnalysisItemResponse;
import com.bidradar.analysis.dto.response.AnalysisJobResponse;
import com.bidradar.analysis.dto.response.AnalysisRequestResponse;
import com.bidradar.analysis.dto.response.AnalysisSourceFileResponse;
import com.bidradar.analysis.dto.response.BidAnalysisResponse;
import com.bidradar.bid.domain.BidAttachment;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/** 작업, 대상 파일, 첨부파일, 문서별 결과를 함께 조합하고 JSONB 항목을 읽어야 해서 수동 매퍼로 둔다. */
@Component
@RequiredArgsConstructor
public class AnalysisMapper {

    private static final TypeReference<List<AnalysisItemResponse>> ITEMS = new TypeReference<>() {};

    private final ObjectMapper objectMapper;

    public AnalysisRequestResponse toRequestResponse(AnalysisJob job) {
        return new AnalysisRequestResponse(job.getId(), job.getStatus());
    }

    /**
     * @param attachments 공고의 첨부파일 (ID 기준)
     * @param documents   이 작업의 문서별 결과 (첨부파일 ID 기준). 분석이 끝나지 않은 파일은 없다
     */
    public AnalysisJobResponse toJobResponse(AnalysisJob job,
                                             List<AnalysisJobAttachment> targets,
                                             Map<Long, BidAttachment> attachments,
                                             Map<Long, DocumentAnalysis> documents) {
        List<AnalysisDocumentResponse> documentResponses = targets.stream()
                .map(target -> {
                    Long attachmentId = target.getId().getBidAttachmentId();
                    BidAttachment attachment = attachments.get(attachmentId);
                    DocumentAnalysis document = documents.get(attachmentId);
                    return new AnalysisDocumentResponse(
                            attachmentId,
                            attachment == null ? null : attachment.getFileName(),
                            document == null ? null : document.getStatus(),
                            document == null ? null : document.getErrorMessage(),
                            document == null ? null : document.isTruncated());
                })
                .toList();
        return new AnalysisJobResponse(job.getId(), job.getStatus(), job.getErrorMessage(),
                job.getCreatedAt(), job.getFinishedAt(), documentResponses);
    }

    /**
     * @param sources     결과를 만든 작업의 대상 파일 (우선순위 순)
     * @param attachments 공고의 첨부파일 (ID 기준). 이전 차수 첨부도 담는다
     */
    public BidAnalysisResponse toResultResponse(BidAnalysis analysis,
                                                List<AnalysisJobAttachment> sources,
                                                Map<Long, BidAttachment> attachments) {
        List<AnalysisSourceFileResponse> sourceFiles = sources.stream()
                .map(source -> attachments.get(source.getId().getBidAttachmentId()))
                .filter(Objects::nonNull)
                .map(attachment -> new AnalysisSourceFileResponse(
                        attachment.getId(), attachment.getFileName(), attachment.isSuperseded()))
                .toList();
        return new BidAnalysisResponse(
                analysis.getAnalysisJob().getId(),
                analysis.getAnalyzedAt(),
                analysis.getSummary(),
                readItems(analysis.getQualificationRequirements()),
                readItems(analysis.getRequiredDocuments()),
                readItems(analysis.getRisks()),
                readItems(analysis.getChecklist()),
                sourceFiles);
    }

    /** AI Worker가 저장한 {@code [{"text", "sourceAttachmentIds"}]}를 그대로 읽는다. */
    private List<AnalysisItemResponse> readItems(String json) {
        try {
            return objectMapper.readValue(json, ITEMS);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("분석 결과 항목 형식이 올바르지 않습니다.", e);
        }
    }
}
