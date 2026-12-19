package com.bidradar.analysis.service;

import com.bidradar.analysis.domain.AnalysisJobAttachment;
import com.bidradar.analysis.domain.AnalysisJobFailure;
import com.bidradar.analysis.infra.AiWorkerClient;
import com.bidradar.analysis.infra.AiWorkerUnavailableException;
import com.bidradar.analysis.repository.AnalysisJobAttachmentRepository;
import com.bidradar.bid.domain.BidAttachment;
import com.bidradar.bid.domain.BidNotice;
import com.bidradar.bid.domain.BidStatus;
import com.bidradar.bid.repository.BidAttachmentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class AnalysisJobRunnerTest {

    static final Long JOB_ID = 100L;
    static final Long NOTICE_ID = 1L;

    @Mock
    AnalysisJobAttachmentRepository analysisJobAttachmentRepository;
    @Mock
    BidAttachmentRepository bidAttachmentRepository;
    @Mock
    AttachmentPreparationService attachmentPreparationService;
    @Mock
    AiWorkerClient aiWorkerClient;
    @Mock
    AnalysisJobFailureRecorder analysisJobFailureRecorder;
    @InjectMocks
    AnalysisJobRunner runner;

    final BidAttachment first = attachment(12L);
    final BidAttachment second = attachment(10L);

    @BeforeEach
    void targets() {
        given(analysisJobAttachmentRepository.findByIdAnalysisJobIdOrderByPriority(JOB_ID)).willReturn(List.of(
                AnalysisJobAttachment.create(JOB_ID, 12L, 1), AnalysisJobAttachment.create(JOB_ID, 10L, 2)));
        // DB는 ID 순으로 돌려줄 수 있다
        given(bidAttachmentRepository.findAllById(List.of(12L, 10L))).willReturn(List.of(second, first));
    }

    @Test
    @DisplayName("대상 파일을 우선순위 순으로 받은 뒤 AI Worker에 분석을 맡긴다")
    void 파일을_받고_AI_Worker에_맡긴다() {
        // given
        given(attachmentPreparationService.prepare(NOTICE_ID, List.of(first, second)))
                .willReturn(new AttachmentPreparation(List.of(12L), List.of(10L)));
        given(aiWorkerClient.requestAnalysis(JOB_ID)).willReturn(true);

        // when
        runner.run(JOB_ID, NOTICE_ID);

        // then
        verify(aiWorkerClient).requestAnalysis(JOB_ID);
        verify(analysisJobFailureRecorder, never()).failIfPending(anyLong(), any());
    }

    @Test
    @DisplayName("AI Worker에 연결하지 못하면 작업을 연결 실패로 정리한다")
    void AI_Worker에_연결하지_못하면_실패로_정리한다() {
        // given
        given(attachmentPreparationService.prepare(NOTICE_ID, List.of(first, second)))
                .willReturn(new AttachmentPreparation(List.of(12L, 10L), List.of()));
        given(aiWorkerClient.requestAnalysis(JOB_ID))
                .willThrow(new AiWorkerUnavailableException("connection refused", null));

        // when
        runner.run(JOB_ID, NOTICE_ID);

        // then
        verify(analysisJobFailureRecorder).failIfPending(JOB_ID, AnalysisJobFailure.AI_WORKER_UNAVAILABLE);
    }

    @Test
    @DisplayName("준비 중 예상하지 못한 오류가 나면 작업을 준비 실패로 정리한다")
    void 준비_중_오류는_준비_실패로_정리한다() {
        // given
        given(attachmentPreparationService.prepare(NOTICE_ID, List.of(first, second)))
                .willThrow(new IllegalStateException("디스크 오류"));

        // when
        runner.run(JOB_ID, NOTICE_ID);

        // then
        verify(analysisJobFailureRecorder).failIfPending(JOB_ID, AnalysisJobFailure.PREPARATION_FAILED);
        verify(aiWorkerClient, never()).requestAnalysis(anyLong());
    }

    @Test
    @DisplayName("AI Worker가 이미 대기 중이 아닌 작업이라고 답하면 상태를 건드리지 않는다")
    void 대기_중이_아니라는_답이면_건드리지_않는다() {
        // given
        given(attachmentPreparationService.prepare(NOTICE_ID, List.of(first, second)))
                .willReturn(new AttachmentPreparation(List.of(12L, 10L), List.of()));
        given(aiWorkerClient.requestAnalysis(JOB_ID)).willReturn(false);

        // when
        runner.run(JOB_ID, NOTICE_ID);

        // then
        verify(analysisJobFailureRecorder, never()).failIfPending(anyLong(), any());
    }

    @Test
    @DisplayName("실패 기록마저 실패해도 예외를 밖으로 던지지 않는다")
    void 실패_기록이_실패해도_던지지_않는다() {
        // given
        given(attachmentPreparationService.prepare(NOTICE_ID, List.of(first, second)))
                .willThrow(new IllegalStateException("디스크 오류"));
        given(analysisJobFailureRecorder.failIfPending(JOB_ID, AnalysisJobFailure.PREPARATION_FAILED))
                .willThrow(new IllegalStateException("DB 연결 끊김"));

        // when // then (예외 없이 끝난다)
        runner.run(JOB_ID, NOTICE_ID);
    }

    private static BidAttachment attachment(Long id) {
        BidNotice notice = BidNotice.create("20250001", "G2B", "테스트 공고", BidStatus.OPEN);
        BidAttachment attachment = BidAttachment.create(notice, "문서" + id + ".pdf", "https://example.com/" + id);
        ReflectionTestUtils.setField(attachment, "id", id);
        return attachment;
    }
}
