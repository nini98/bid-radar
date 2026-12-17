package com.bidradar.analysis.service;

import com.bidradar.bid.domain.BidAttachment;
import com.bidradar.bid.domain.BidNotice;
import com.bidradar.bid.domain.BidStatus;
import com.bidradar.bid.infra.AttachmentDownloadException;
import com.bidradar.bid.infra.AttachmentDownloader;
import com.bidradar.bid.repository.BidAttachmentRepository;
import com.bidradar.bid.service.BidAttachmentRecorder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class AttachmentPreparationServiceTest {

    static final Long NOTICE_ID = 1L;

    @Mock
    BidAttachmentRepository bidAttachmentRepository;
    @Mock
    AnalysisTargetSelector analysisTargetSelector;
    @Mock
    AttachmentDownloader attachmentDownloader;
    @Mock
    BidAttachmentRecorder bidAttachmentRecorder;
    @InjectMocks
    AttachmentPreparationService service;

    @Test
    @DisplayName("고른 파일을 받아 저장 경로와 크기를 기록한다")
    void 고른_파일을_받아_기록한다() {
        // given
        selected(attachment(10L, "제안요청서.HWP"));
        given(attachmentDownloader.download("https://example.com/10", "1/10.hwp")).willReturn(2048L);

        // when
        AttachmentPreparation result = service.prepare(NOTICE_ID);

        // then
        assertThat(result.readyAttachmentIds()).containsExactly(10L);
        verify(bidAttachmentRecorder).recordDownloaded(10L, "1/10.hwp", "HWP", 2048L);
    }

    @Test
    @DisplayName("이미 받은 파일은 다시 요청하지 않는다")
    void 이미_받은_파일은_다시_요청하지_않는다() {
        // given
        selected(downloaded(10L));
        given(attachmentDownloader.exists("1/10.pdf")).willReturn(true);

        // when
        AttachmentPreparation result = service.prepare(NOTICE_ID);

        // then
        assertThat(result.readyAttachmentIds()).containsExactly(10L);
        verify(attachmentDownloader, never()).download(anyString(), anyString());
    }

    @Test
    @DisplayName("받은 기록은 있지만 파일이 사라졌으면 같은 경로에 다시 받는다")
    void 사라진_파일은_다시_받는다() {
        // given
        selected(downloaded(10L));
        given(attachmentDownloader.exists("1/10.pdf")).willReturn(false);

        // when
        AttachmentPreparation result = service.prepare(NOTICE_ID);

        // then
        assertThat(result.readyAttachmentIds()).containsExactly(10L);
        verify(attachmentDownloader).download("https://example.com/10", "1/10.pdf");
        verify(bidAttachmentRecorder, never()).recordDownloaded(any(), any(), any(), anyLong());
    }

    @Test
    @DisplayName("하나를 받지 못해도 나머지는 저장하고 실패한 파일을 알려준다")
    void 하나가_실패해도_나머지는_저장한다() {
        // given
        selected(attachment(10L, "제안요청서.pdf"), attachment(11L, "공고문.pdf"));
        given(attachmentDownloader.download(eq("https://example.com/10"), anyString()))
                .willThrow(new AttachmentDownloadException("HTTP 422"));
        given(attachmentDownloader.download(eq("https://example.com/11"), anyString())).willReturn(100L);

        // when
        AttachmentPreparation result = service.prepare(NOTICE_ID);

        // then
        assertThat(result.readyAttachmentIds()).containsExactly(11L);
        assertThat(result.failedAttachmentIds()).containsExactly(10L);
    }

    @Test
    @DisplayName("분석할 파일이 없으면 대상 없음으로 구분된다")
    void 분석할_파일이_없으면_대상_없음이다() {
        // given
        selected();

        // when // then
        assertThat(service.prepare(NOTICE_ID).hasNoTarget()).isTrue();
    }

    private void selected(BidAttachment... targets) {
        given(bidAttachmentRepository.findByBidNoticeIdOrderById(NOTICE_ID)).willReturn(List.of(targets));
        given(analysisTargetSelector.select(List.of(targets))).willReturn(List.of(targets));
    }

    private static BidAttachment downloaded(Long id) {
        BidAttachment attachment = attachment(id, "공고문.pdf");
        attachment.markAsDownloaded("1/" + id + ".pdf", "PDF", 100L);
        return attachment;
    }

    private static BidAttachment attachment(Long id, String fileName) {
        BidNotice notice = BidNotice.create("20250001", "G2B", "테스트 공고", BidStatus.OPEN);
        BidAttachment attachment = BidAttachment.create(notice, fileName, "https://example.com/" + id);
        ReflectionTestUtils.setField(attachment, "id", id);
        return attachment;
    }
}
