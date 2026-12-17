package com.bidradar.bid.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BidAttachmentTest {

    private final BidAttachment attachment = BidAttachment.create(
            BidNotice.create("20250001", "G2B", "테스트 공고", BidStatus.OPEN), "제안요청서.pdf", "https://example.com/1");

    @Test
    @DisplayName("다운로드가 끝나면 저장 경로, 형식, 크기를 함께 기록한다")
    void 다운로드_완료_정보를_함께_기록한다() {
        // when
        attachment.markAsDownloaded("1/10.pdf", "PDF", 1024L);

        // then
        assertThat(attachment.isDownloaded()).isTrue();
        assertThat(attachment.getStoragePath()).isEqualTo("1/10.pdf");
        assertThat(attachment.getFileType()).isEqualTo("PDF");
        assertThat(attachment.getFileSize()).isEqualTo(1024L);
    }

    @Test
    @DisplayName("이미 다운로드된 파일은 다시 완료 처리할 수 없다")
    void 이미_다운로드된_파일은_다시_완료_처리할_수_없다() {
        // given
        attachment.markAsDownloaded("1/10.pdf", "PDF", 1024L);

        // when // then
        assertThatThrownBy(() -> attachment.markAsDownloaded("1/10.pdf", "PDF", 1024L))
                .isInstanceOf(IllegalStateException.class);
    }
}
