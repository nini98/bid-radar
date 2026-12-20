package com.bidradar.analysis.service;

import com.bidradar.analysis.domain.AnalysisJob;
import com.bidradar.analysis.domain.AnalysisJobAttachment;
import com.bidradar.analysis.domain.AnalysisJobStatus;
import com.bidradar.analysis.event.AnalysisRequestedEvent;
import com.bidradar.analysis.repository.AnalysisJobAttachmentRepository;
import com.bidradar.analysis.repository.AnalysisJobRepository;
import com.bidradar.bid.domain.BidAttachment;
import com.bidradar.bid.domain.BidNotice;
import com.bidradar.bid.domain.BidStatus;
import com.bidradar.bid.repository.BidAttachmentRepository;
import com.bidradar.bid.repository.BidNoticeRepository;
import com.bidradar.common.exception.ApiException;
import com.bidradar.common.response.ResultCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class AnalysisJobCreatorTest {

    static final Long NOTICE_ID = 1L;
    static final Long JOB_ID = 100L;

    @Mock
    BidNoticeRepository bidNoticeRepository;
    @Mock
    BidAttachmentRepository bidAttachmentRepository;
    @Mock
    AnalysisTargetSelector analysisTargetSelector;
    @Mock
    AnalysisJobRepository analysisJobRepository;
    @Mock
    AnalysisJobAttachmentRepository analysisJobAttachmentRepository;
    @Mock
    ApplicationEventPublisher eventPublisher;
    @InjectMocks
    AnalysisJobCreator creator;

    final BidNotice notice = BidNotice.create("20250001", "G2B", "테스트 공고", BidStatus.OPEN);

    @Test
    @DisplayName("고른 파일을 우선순위 순으로 기록하고 대기 중인 작업을 만든 뒤 준비 시작 신호를 보낸다")
    void 작업과_대상_파일을_만든다() {
        // given
        List<BidAttachment> all = List.of(attachment(10L), attachment(11L), attachment(12L));
        given(bidNoticeRepository.findById(NOTICE_ID)).willReturn(Optional.of(notice));
        given(bidAttachmentRepository.findByBidNoticeIdAndSupersededFalseOrderById(NOTICE_ID)).willReturn(all);
        given(analysisTargetSelector.select(all)).willReturn(List.of(all.get(2), all.get(0)));
        given(analysisJobRepository.save(any())).willAnswer(invocation -> withId(invocation.getArgument(0)));

        // when
        AnalysisJob job = creator.create(NOTICE_ID);

        // then
        assertThat(job.getStatus()).isEqualTo(AnalysisJobStatus.PENDING);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<AnalysisJobAttachment>> targets = ArgumentCaptor.forClass(List.class);
        verify(analysisJobAttachmentRepository).saveAll(targets.capture());
        assertThat(targets.getValue())
                .extracting(t -> t.getId().getAnalysisJobId(), t -> t.getId().getBidAttachmentId(), t -> t.getPriority())
                .containsExactly(tuple(JOB_ID, 12L, (short) 1), tuple(JOB_ID, 10L, (short) 2));
        verify(eventPublisher).publishEvent(new AnalysisRequestedEvent(JOB_ID, NOTICE_ID));
    }

    @Test
    @DisplayName("없는 공고는 404로 거절한다")
    void 없는_공고는_거절한다() {
        // given
        given(bidNoticeRepository.findById(NOTICE_ID)).willReturn(Optional.empty());

        // when // then
        assertThatThrownBy(() -> creator.create(NOTICE_ID))
                .isInstanceOf(ApiException.class)
                .extracting("resultCode").isEqualTo(ResultCode.NOT_FOUND);
        verify(analysisJobRepository, never()).save(any());
    }

    @Test
    @DisplayName("분석할 수 있는 첨부파일이 없으면 작업을 만들지 않는다")
    void 분석할_파일이_없으면_거절한다() {
        // given
        given(bidNoticeRepository.findById(NOTICE_ID)).willReturn(Optional.of(notice));
        given(bidAttachmentRepository.findByBidNoticeIdAndSupersededFalseOrderById(NOTICE_ID)).willReturn(List.of());
        given(analysisTargetSelector.select(List.of())).willReturn(List.of());

        // when // then
        assertThatThrownBy(() -> creator.create(NOTICE_ID))
                .isInstanceOf(ApiException.class)
                .extracting("resultCode").isEqualTo(ResultCode.ANALYSIS_NO_TARGET);
        verify(analysisJobRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    @DisplayName("진행 중인 작업이 있으면 새 작업을 만들지 않는다")
    void 진행_중이면_거절한다() {
        // given
        List<BidAttachment> all = List.of(attachment(10L));
        given(bidNoticeRepository.findById(NOTICE_ID)).willReturn(Optional.of(notice));
        given(bidAttachmentRepository.findByBidNoticeIdAndSupersededFalseOrderById(NOTICE_ID)).willReturn(all);
        given(analysisTargetSelector.select(all)).willReturn(all);
        given(analysisJobRepository.existsByBidNoticeIdAndStatusIn(NOTICE_ID, AnalysisJobStatus.ACTIVE)).willReturn(true);

        // when // then
        assertThatThrownBy(() -> creator.create(NOTICE_ID))
                .isInstanceOf(ApiException.class)
                .extracting("resultCode").isEqualTo(ResultCode.ANALYSIS_IN_PROGRESS);
        verify(analysisJobRepository, never()).save(any());
    }

    private static AnalysisJob withId(AnalysisJob job) {
        ReflectionTestUtils.setField(job, "id", JOB_ID);
        return job;
    }

    private BidAttachment attachment(Long id) {
        BidAttachment attachment = BidAttachment.create(notice, "제안요청서" + id + ".pdf", "https://example.com/" + id);
        ReflectionTestUtils.setField(attachment, "id", id);
        return attachment;
    }
}
