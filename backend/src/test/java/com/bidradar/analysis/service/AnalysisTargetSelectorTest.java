package com.bidradar.analysis.service;

import com.bidradar.bid.domain.BidAttachment;
import com.bidradar.bid.domain.BidNotice;
import com.bidradar.bid.domain.BidStatus;
import com.bidradar.config.AttachmentProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.util.unit.DataSize;

import java.nio.file.Path;
import java.text.Normalizer;
import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class AnalysisTargetSelectorTest {

    private final AnalysisTargetSelector selector = new AnalysisTargetSelector(new AttachmentProperties(
            Path.of("unused"), DataSize.ofMegabytes(50), 3, Duration.ofSeconds(5), Duration.ofSeconds(30)));

    @Test
    @DisplayName("제안요청서, 과업지시서, 공고문, 평가기준 순으로 최대 3개를 고른다")
    void 우선순위대로_최대_3개를_고른다() {
        // when
        List<String> selected = select("평가기준.pdf", "입찰공고문.hwp", "과업지시서.hwpx", "제안요청서.pdf");

        // then
        assertThat(selected).containsExactly("제안요청서.pdf", "과업지시서.hwpx", "입찰공고문.hwp");
    }

    @Test
    @DisplayName("앞선 문서가 3개를 넘어도 공고문은 반드시 고르고, 대신 순위가 가장 낮은 문서를 뺀다")
    void 공고문은_개수_제한에_밀리지_않는다() {
        // when
        List<String> selected = select("입찰공고문.pdf", "과업지시서.pdf", "공사시방서.pdf", "제안요청서.pdf", "정정공고문.pdf");

        // then
        assertThat(selected).containsExactly("제안요청서.pdf", "과업지시서.pdf", "입찰공고문.pdf");
    }

    @Test
    @DisplayName("공고문이 없으면 순위대로 3개를 고른다")
    void 공고문이_없으면_순위대로_고른다() {
        // when
        List<String> selected = select("과업지시서.pdf", "공사시방서.pdf", "물품규격서.pdf", "제안요청서.pdf");

        // then
        assertThat(selected).containsExactly("제안요청서.pdf", "과업지시서.pdf", "공사시방서.pdf");
    }

    @ParameterizedTest
    @ValueSource(strings = {"일반사양서(분말 하소로).hwp", "공사시방서.pdf", "2. 구매설명서.hwp", "물품 규격서.pdf"})
    @DisplayName("사양서, 시방서, 구매설명서는 과업지시서와 같은 순위로 공고문보다 먼저 고른다")
    void 물품_공고의_핵심_문서를_공고문보다_먼저_고른다(String fileName) {
        // when
        List<String> selected = select("입찰공고문.pdf", fileName);

        // then
        assertThat(selected).containsExactly(fileName, "입찰공고문.pdf");
    }

    @Test
    @DisplayName("같은 문서가 여러 형식으로 있으면 PDF 하나만 고른다")
    void 같은_문서는_PDF_하나만_고른다() {
        // when
        List<String> selected = select("입찰 공고문.hwp", "입찰 공고문.hwpx", "입찰 공고문.pdf");

        // then
        assertThat(selected).containsExactly("입찰 공고문.pdf");
    }

    @Test
    @DisplayName("한글 자모가 분리된 파일명도 같은 문서로 알아본다")
    void 자모가_분리된_파일명도_알아본다() {
        // given
        String decomposed = Normalizer.normalize("제안요청서.pdf", Normalizer.Form.NFD);

        // when
        List<String> selected = select("제안요청서.hwp", decomposed);

        // then
        assertThat(selected).containsExactly(decomposed);
    }

    @ParameterizedTest
    @ValueSource(strings = {"제안요청서+입찰서류양식.hwp", "(수의견적 공고문)양식어장 진입로 공사.pdf"})
    @DisplayName("핵심 단어가 있으면 제외 단어가 함께 있어도 고른다")
    void 핵심_단어가_있으면_제외하지_않는다(String fileName) {
        // when // then
        assertThat(select(fileName)).containsExactly(fileName);
    }

    @ParameterizedTest
    @ValueSource(strings = {"입찰서 양식.hwp", "개인정보 동의서.pdf", "산출내역서.pdf", "평가 별지 서식.hwp"})
    @DisplayName("핵심 단어 없이 제외 단어만 있으면 다른 파일이 없어도 고르지 않는다")
    void 제외_단어만_있으면_고르지_않는다(String fileName) {
        // when // then
        assertThat(select(fileName)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"제안요청서.zip", "공고문.docx", "과업내역.xlsx", "확장자없는공고문"})
    @DisplayName("지원하지 않는 형식은 고르지 않는다")
    void 지원하지_않는_형식은_고르지_않는다(String fileName) {
        // when // then
        assertThat(select(fileName)).isEmpty();
    }

    @Test
    @DisplayName("종류를 알 수 있는 문서가 없으면 나머지 문서를 고른다")
    void 핵심_문서가_없으면_나머지를_고른다() {
        // when // then
        assertThat(select("용역설계서.hwp", "입찰서 양식.hwp")).containsExactly("용역설계서.hwp");
    }

    @Test
    @DisplayName("종류를 알 수 있는 문서가 있으면 나머지 문서로 자리를 채우지 않는다")
    void 핵심_문서가_있으면_나머지를_고르지_않는다() {
        // when // then
        assertThat(select("용역설계서.hwp", "입찰공고문.pdf")).containsExactly("입찰공고문.pdf");
    }

    private List<String> select(String... fileNames) {
        BidNotice notice = BidNotice.create("20250001", "G2B", "테스트 공고", BidStatus.OPEN);
        List<BidAttachment> attachments = Stream.of(fileNames)
                .map(name -> BidAttachment.create(notice, name, "https://example.com/file"))
                .toList();
        return selector.select(attachments).stream().map(BidAttachment::getFileName).toList();
    }
}
