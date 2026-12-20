package com.bidradar.bid.service;

import com.bidradar.bid.domain.BidAttachment;
import com.bidradar.bid.domain.BidNotice;
import com.bidradar.bid.domain.BidStatus;
import com.bidradar.bid.domain.LicenseRestrictions;
import com.bidradar.bid.event.BidNoticeCollectedEvent;
import com.bidradar.bid.infra.dto.G2bNoticeItem;
import com.bidradar.bid.repository.BidAttachmentRepository;
import com.bidradar.bid.repository.BidNoticeRepository;
import com.bidradar.bid.service.BidNoticeProcessor.ProcessResult;
import com.bidradar.common.config.ClockConfig;
import com.bidradar.config.JpaConfig;
import com.bidradar.support.IntegrationTestBase;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({BidNoticeProcessor.class, G2bNoticeMapper.class, JpaConfig.class, ClockConfig.class})
@RecordApplicationEvents
class BidNoticeProcessorTest extends IntegrationTestBase {

    @Autowired
    BidNoticeProcessor processor;

    @Autowired
    BidNoticeRepository bidNoticeRepository;

    @Autowired
    BidAttachmentRepository bidAttachmentRepository;

    @Autowired
    ApplicationEvents events;

    @Autowired
    TestEntityManager entityManager;

    @MockitoBean
    ObjectMapper objectMapper;

    @BeforeEach
    void setUp() throws Exception {
        when(objectMapper.writeValueAsString(any())).thenReturn("{}");
    }

    @Test
    @DisplayName("공고를 처리하면 DB에 저장된다")
    void 공고를_처리하면_DB에_저장된다() {
        // given
        G2bNoticeItem item = createItem("20250001");

        // when
        processor.process(item, NoticeRestrictions.unknown());

        // then
        assertThat(bidNoticeRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("공고를 신규 저장하면 BidNoticeCollectedEvent가 발행된다")
    void 공고를_신규저장하면_이벤트가_발행된다() {
        // given
        G2bNoticeItem item = createItem("20250001");

        // when
        processor.process(item, NoticeRestrictions.unknown());

        // then
        assertThat(events.stream(BidNoticeCollectedEvent.class)).hasSize(1);
    }

    @Test
    @DisplayName("같은 공고를 두 번 처리해도 중복 저장되지 않는다")
    void 같은_공고를_두번_처리해도_중복저장되지않는다() {
        // given
        G2bNoticeItem item = createItem("20250001");

        // when
        processor.process(item, NoticeRestrictions.unknown());
        processor.process(item, NoticeRestrictions.unknown());

        // then
        assertThat(bidNoticeRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("중복 공고는 이벤트가 다시 발행되지 않는다")
    void 중복_공고는_이벤트가_다시_발행되지_않는다() {
        // given
        G2bNoticeItem item = createItem("20250001");
        processor.process(item, NoticeRestrictions.unknown());

        // when
        processor.process(item, NoticeRestrictions.unknown());

        // then
        assertThat(events.stream(BidNoticeCollectedEvent.class)).hasSize(1);
    }

    @Test
    @DisplayName("첨부파일이 있는 공고를 처리하면 첨부파일도 함께 저장된다")
    void 첨부파일이_있는_공고를_처리하면_첨부파일도_저장된다() {
        // given
        G2bNoticeItem item = createItemWithAttachment("20250002");

        // when
        processor.process(item, NoticeRestrictions.unknown());

        // then
        assertThat(bidNoticeRepository.count()).isEqualTo(1);
        assertThat(bidAttachmentRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("새 공고는 참가 가능 지역을 담아 저장한다")
    void 새_공고는_참가가능지역을_담아_저장한다() {
        // when
        ProcessResult result = processor.process(createItem("20250001"), region("부산광역시"));

        // then
        assertThat(result).isEqualTo(ProcessResult.SAVED);
        assertThat(bidNoticeRepository.findByExternalNoticeId("20250001").orElseThrow().getRegionRestriction())
                .isEqualTo("부산광역시");
    }

    @Test
    @DisplayName("이미 있는 공고에 참가 가능 지역이 새로 들어오면 채우고 다시 계산하도록 이벤트를 발행한다")
    void 기존_공고에_지역제한이_들어오면_갱신하고_이벤트를_발행한다() {
        // given
        processor.process(createItem("20250001"), NoticeRestrictions.unknown());

        // when
        ProcessResult result = processor.process(createItem("20250001"), region(""));

        // then
        assertThat(result).isEqualTo(ProcessResult.UPDATED);
        assertThat(bidNoticeRepository.findByExternalNoticeId("20250001").orElseThrow().getRegionRestriction()).isEmpty();
        assertThat(events.stream(BidNoticeCollectedEvent.class)).hasSize(2);
    }

    @Test
    @DisplayName("참가 가능 지역이 같으면 갱신도 재계산도 하지 않는다")
    void 지역제한이_같으면_재계산하지_않는다() {
        // given
        processor.process(createItem("20250001"), region("부산광역시"));

        // when
        ProcessResult result = processor.process(createItem("20250001"), region("부산광역시"));

        // then
        assertThat(result).isEqualTo(ProcessResult.SKIPPED);
        assertThat(events.stream(BidNoticeCollectedEvent.class)).hasSize(1);
    }

    @Test
    @DisplayName("이번에 참가 가능 지역을 받지 못했으면(null) 이미 저장된 값을 지우지 않는다")
    void 지역제한을_받지_못하면_기존값을_유지한다() {
        // given
        processor.process(createItem("20250001"), region("부산광역시"));

        // when
        ProcessResult result = processor.process(createItem("20250001"), NoticeRestrictions.unknown());

        // then
        assertThat(result).isEqualTo(ProcessResult.SKIPPED);
        assertThat(bidNoticeRepository.findByExternalNoticeId("20250001").orElseThrow().getRegionRestriction())
                .isEqualTo("부산광역시");
    }

    @Test
    @DisplayName("참가 가능 지역이 34곳이어도 저장된다")
    void 긴_지역_목록도_저장된다() {
        // given
        String longList = String.join(", ", java.util.Collections.nCopies(34, "전남광주통합특별시 해남군"));

        // when
        processor.process(createItem("20250001"), region(longList));

        // then
        bidNoticeRepository.flush();
        assertThat(bidNoticeRepository.findByExternalNoticeId("20250001").orElseThrow().getRegionRestriction())
                .isEqualTo(longList);
    }

    @Test
    @DisplayName("면허제한(그룹, 허용 업종, 주력분야)이 JSONB로 저장되고 그대로 다시 읽힌다")
    void 면허제한이_저장되고_다시_읽힌다() {
        // given
        LicenseRestrictions licenses = sampleLicenses();

        // when
        processor.process(createItem("20250001"), new NoticeRestrictions(null, licenses));
        entityManager.flush();
        entityManager.clear();

        // then
        assertThat(bidNoticeRepository.findByExternalNoticeId("20250001").orElseThrow().getLicenseRestrictions())
                .isEqualTo(licenses);
    }

    @Test
    @DisplayName("면허제한이 같으면 DB에서 다시 읽은 뒤에도 갱신도 재계산도 하지 않는다")
    void 면허제한이_같으면_재계산하지_않는다() {
        // given
        processor.process(createItem("20250001"), new NoticeRestrictions("", sampleLicenses()));
        entityManager.flush();
        entityManager.clear();

        // when
        ProcessResult result = processor.process(createItem("20250001"), new NoticeRestrictions("", sampleLicenses()));

        // then
        assertThat(result).isEqualTo(ProcessResult.SKIPPED);
        assertThat(events.stream(BidNoticeCollectedEvent.class)).hasSize(1);
    }

    @Test
    @DisplayName("지역 제한과 면허제한이 함께 바뀌어도 재계산 이벤트는 한 번만 발행한다")
    void 둘_다_바뀌어도_이벤트는_한_번() {
        // given
        processor.process(createItem("20250001"), NoticeRestrictions.unknown());

        // when
        ProcessResult result = processor.process(createItem("20250001"), new NoticeRestrictions("부산광역시", sampleLicenses()));

        // then
        assertThat(result).isEqualTo(ProcessResult.UPDATED);
        BidNotice notice = bidNoticeRepository.findByExternalNoticeId("20250001").orElseThrow();
        assertThat(notice.getRegionRestriction()).isEqualTo("부산광역시");
        assertThat(notice.getLicenseRestrictions()).isEqualTo(sampleLicenses());
        assertThat(events.stream(BidNoticeCollectedEvent.class)).hasSize(2);
    }

    @Test
    @DisplayName("이번에 면허제한을 받지 못했으면(null) 이미 저장된 값을 지우지 않고, 지역 제한만 바뀌어도 갱신한다")
    void 면허제한을_받지_못하면_기존값을_유지한다() {
        // given
        processor.process(createItem("20250001"), new NoticeRestrictions("", sampleLicenses()));

        // when
        ProcessResult result = processor.process(createItem("20250001"), new NoticeRestrictions("부산광역시", null));

        // then
        assertThat(result).isEqualTo(ProcessResult.UPDATED);
        assertThat(bidNoticeRepository.findByExternalNoticeId("20250001").orElseThrow().getLicenseRestrictions())
                .isEqualTo(sampleLicenses());
    }

    @Test
    @DisplayName("분류명이 비어 있는 기존 공고는 다시 수집할 때 분류명을 채우고 다시 계산한다")
    void 비어_있는_분류명을_채우고_재계산한다() {
        // given: 분류명 수집 전에 저장된 공고
        processor.process(createItem("20250001"), NoticeRestrictions.unknown());

        // when
        ProcessResult result = processor.process(createItemWithClassification("20250001", "토목공사"),
                NoticeRestrictions.unknown());

        // then
        assertThat(result).isEqualTo(ProcessResult.UPDATED);
        assertThat(bidNoticeRepository.findByExternalNoticeId("20250001").orElseThrow().getQualificationSummary())
                .isEqualTo("토목공사");
        assertThat(events.stream(BidNoticeCollectedEvent.class)).hasSize(2);
    }

    @Test
    @DisplayName("분류명이 이미 있으면 다른 값이 와도 바꾸지 않고 다시 계산하지 않는다")
    void 이미_있는_분류명은_바꾸지_않는다() {
        // given
        processor.process(createItemWithClassification("20250001", "토목공사"), NoticeRestrictions.unknown());

        // when
        ProcessResult result = processor.process(createItemWithClassification("20250001", "건축공사"),
                NoticeRestrictions.unknown());

        // then
        assertThat(result).isEqualTo(ProcessResult.SKIPPED);
        assertThat(bidNoticeRepository.findByExternalNoticeId("20250001").orElseThrow().getQualificationSummary())
                .isEqualTo("토목공사");
        assertThat(events.stream(BidNoticeCollectedEvent.class)).hasSize(1);
    }

    @Test
    @DisplayName("처음 받은 행이 변경공고(001)여도 그 차수로 새로 저장한다")
    void 처음_받은_변경공고는_그_차수로_저장() {
        // when
        ProcessResult result = processor.process(revision("R1", "001", "변경공고", "정정 공고", "2025-06-25 18:00:00", null), region(""));

        // then
        BidNotice saved = bidNoticeRepository.findByExternalNoticeId("R1").orElseThrow();
        assertThat(result).isEqualTo(ProcessResult.SAVED);
        assertThat(saved.getNoticeOrder()).isEqualTo(1);
        assertThat(saved.getStatus()).isEqualTo(BidStatus.OPEN);
    }

    @Test
    @DisplayName("처음 받은 행이 취소공고면 취소 상태로 저장하고 적합도를 계산하지 않는다")
    void 처음_받은_취소공고는_취소상태로_저장() {
        // when
        ProcessResult result = processor.process(revision("R1", "001", "취소공고", "[취소] 공고", "2025-06-20 18:00:00", null), region(""));

        // then
        BidNotice saved = bidNoticeRepository.findByExternalNoticeId("R1").orElseThrow();
        assertThat(result).isEqualTo(ProcessResult.SAVED);
        assertThat(saved.getStatus()).isEqualTo(BidStatus.CANCELED);
        assertThat(events.stream(BidNoticeCollectedEvent.class)).isEmpty();
    }

    @Test
    @DisplayName("더 큰 차수(변경공고)를 받으면 공고명·마감일·예산·참가 제한을 바꾸고 다시 계산한다. 공고일은 처음 값을 유지한다")
    void 더_큰_차수는_공고_내용을_바꾼다() {
        // given
        processor.process(revision("R1", "000", "등록공고", "원래 공고", "2025-06-20 18:00:00", null), region("서울특별시"));
        events.clear();

        // when
        ProcessResult result = processor.process(
                revision("R1", "001", "변경공고", "정정 공고", "2025-06-27 18:00:00", null, "70000000", "2025-06-18 10:00:00"),
                region("부산광역시"));

        // then
        entityManager.flush();
        entityManager.clear();
        BidNotice saved = bidNoticeRepository.findByExternalNoticeId("R1").orElseThrow();
        assertThat(result).isEqualTo(ProcessResult.REVISED);
        assertThat(saved.getNoticeOrder()).isEqualTo(1);
        assertThat(saved.getTitle()).isEqualTo("정정 공고");
        assertThat(saved.getBidDeadline()).isEqualTo(LocalDateTime.of(2025, 6, 27, 18, 0));
        assertThat(saved.getBudget()).isEqualTo(70_000_000L);
        assertThat(saved.getRegionRestriction()).isEqualTo("부산광역시");
        assertThat(saved.getPublishedAt()).isEqualTo(LocalDateTime.of(2025, 6, 17, 9, 0));
        assertThat(events.stream(BidNoticeCollectedEvent.class)).hasSize(1);
    }

    @Test
    @DisplayName("더 큰 차수를 받으면 기존 첨부는 이전 차수로 돌리고 새 첨부를 저장한다. 현재 첨부에는 새 첨부만 남는다")
    void 더_큰_차수는_첨부를_바꾼다() {
        // given
        processor.process(revision("R1", "000", "등록공고", "원래 공고", "2025-06-20 18:00:00", "공고문.pdf"), region(""));

        // when
        processor.process(revision("R1", "001", "변경공고", "정정 공고", "2025-06-20 18:00:00", "정정공고문.pdf"), region(""));

        // then
        entityManager.flush();
        entityManager.clear();
        Long id = bidNoticeRepository.findByExternalNoticeId("R1").orElseThrow().getId();
        assertThat(bidAttachmentRepository.findByBidNoticeIdOrderById(id))
                .extracting(BidAttachment::getFileName, BidAttachment::isSuperseded)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("공고문.pdf", true),
                        org.assertj.core.groups.Tuple.tuple("정정공고문.pdf", false));
        assertThat(bidAttachmentRepository.findByBidNoticeIdAndSupersededFalseOrderById(id))
                .extracting(BidAttachment::getFileName).containsExactly("정정공고문.pdf");
    }

    @Test
    @DisplayName("첨부 없이 온 더 큰 차수(변경공고)는 기존 첨부를 그대로 둔다")
    void 첨부_없는_변경공고는_기존_첨부_유지() {
        // given
        processor.process(revision("R1", "000", "등록공고", "원래 공고", "2025-06-20 18:00:00", "과업지시서.hwpx"), region(""));

        // when
        processor.process(revision("R1", "001", "변경공고", "원래 공고", "2025-06-27 18:00:00", null), region(""));

        // then
        entityManager.flush();
        entityManager.clear();
        Long id = bidNoticeRepository.findByExternalNoticeId("R1").orElseThrow().getId();
        assertThat(bidAttachmentRepository.findByBidNoticeIdAndSupersededFalseOrderById(id))
                .extracting(BidAttachment::getFileName).containsExactly("과업지시서.hwpx");
    }

    @Test
    @DisplayName("처음 보는 공고의 최신 차수에 첨부가 없으면 같은 날 앞선 차수의 첨부를 저장한다")
    void 새_공고는_앞선_차수_첨부를_저장() {
        // given
        G2bNoticeItem previous = revision("R1", "000", "등록공고", "원래 공고", "2025-06-20 18:00:00", "공고문.pdf");
        G2bNoticeItem latest = revision("R1", "001", "변경공고", "원래 공고", "2025-06-27 18:00:00", null);

        // when
        processor.process(latest, region(""), previous);

        // then
        Long id = bidNoticeRepository.findByExternalNoticeId("R1").orElseThrow().getId();
        assertThat(bidAttachmentRepository.findByBidNoticeIdAndSupersededFalseOrderById(id))
                .extracting(BidAttachment::getFileName).containsExactly("공고문.pdf");
    }

    @Test
    @DisplayName("앞선 차수 첨부가 이미 저장된 차수의 것이면 다시 저장하지 않고 기존 첨부를 둔다")
    void 저장된_차수의_첨부는_다시_저장하지_않는다() {
        // given: 000이 첨부와 함께 이미 저장돼 있다
        G2bNoticeItem previous = revision("R1", "000", "등록공고", "원래 공고", "2025-06-20 18:00:00", "공고문.pdf");
        processor.process(previous, region(""));

        // when: 같은 날 다시 수집해 첨부 없는 001과 첨부 출처 000이 온다
        processor.process(revision("R1", "001", "변경공고", "원래 공고", "2025-06-27 18:00:00", null), region(""), previous);

        // then
        entityManager.flush();
        entityManager.clear();
        Long id = bidNoticeRepository.findByExternalNoticeId("R1").orElseThrow().getId();
        assertThat(bidAttachmentRepository.findByBidNoticeIdOrderById(id))
                .extracting(BidAttachment::getFileName, BidAttachment::isSuperseded)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("공고문.pdf", false));
    }

    @Test
    @DisplayName("더 큰 차수의 취소공고를 받으면 취소 상태가 되고 다시 계산하지 않는다")
    void 더_큰_차수의_취소공고는_취소() {
        // given
        processor.process(revision("R1", "000", "등록공고", "원래 공고", "2025-06-20 18:00:00", null), region(""));
        events.clear();

        // when
        ProcessResult result = processor.process(revision("R1", "001", "취소공고", "[취소] 원래 공고", "2025-06-20 18:00:00", null), region(""));

        // then
        BidNotice saved = bidNoticeRepository.findByExternalNoticeId("R1").orElseThrow();
        assertThat(result).isEqualTo(ProcessResult.REVISED);
        assertThat(saved.getStatus()).isEqualTo(BidStatus.CANCELED);
        assertThat(events.stream(BidNoticeCollectedEvent.class)).isEmpty();
    }

    @Test
    @DisplayName("저장된 것보다 작은 차수를 받으면 공고 내용도 참가 제한도 바꾸지 않는다 (지난 날짜 재수집)")
    void 더_작은_차수는_아무것도_바꾸지_않는다() {
        // given
        processor.process(revision("R1", "001", "변경공고", "정정 공고", "2025-06-27 18:00:00", null), region(""));
        events.clear();

        // when
        ProcessResult result = processor.process(revision("R1", "000", "등록공고", "원래 공고", "2025-06-20 18:00:00", null), region("서울특별시"));

        // then
        BidNotice saved = bidNoticeRepository.findByExternalNoticeId("R1").orElseThrow();
        assertThat(result).isEqualTo(ProcessResult.SKIPPED);
        assertThat(saved.getTitle()).isEqualTo("정정 공고");
        assertThat(saved.getRegionRestriction()).isEmpty();
        assertThat(events.stream(BidNoticeCollectedEvent.class)).isEmpty();
    }

    @Test
    @DisplayName("취소된 공고에 작은 차수가 와도 다시 진행 중이 되지 않는다")
    void 취소된_공고는_작은_차수로_되살아나지_않는다() {
        // given
        processor.process(revision("R1", "001", "취소공고", "[취소] 공고", "2025-06-20 18:00:00", null), region(""));

        // when
        processor.process(revision("R1", "000", "등록공고", "원래 공고", "2025-06-20 18:00:00", null), region(""));

        // then
        assertThat(bidNoticeRepository.findByExternalNoticeId("R1").orElseThrow().getStatus()).isEqualTo(BidStatus.CANCELED);
    }

    @Test
    @DisplayName("더 큰 차수인데 참가 제한을 받지 못했으면 공고 내용만 바꾸고 기존 참가 제한은 남긴다")
    void 더_큰_차수인데_제한_미수집이면_기존_제한_유지() {
        // given
        processor.process(revision("R1", "000", "등록공고", "원래 공고", "2025-06-20 18:00:00", null), region("서울특별시"));

        // when
        processor.process(revision("R1", "001", "변경공고", "정정 공고", "2025-06-20 18:00:00", null), NoticeRestrictions.unknown());

        // then
        BidNotice saved = bidNoticeRepository.findByExternalNoticeId("R1").orElseThrow();
        assertThat(saved.getTitle()).isEqualTo("정정 공고");
        assertThat(saved.getRegionRestriction()).isEqualTo("서울특별시");
    }

    private static NoticeRestrictions region(String region) {
        return new NoticeRestrictions(region, null);
    }

    private static LicenseRestrictions sampleLicenses() {
        return new LicenseRestrictions(List.of(
                new LicenseRestrictions.Group(1, List.of(new LicenseRestrictions.License("4989", "지반조성ㆍ포장공사업",
                        List.of(new LicenseRestrictions.Industry("0001", "토목공사업")),
                        List.of(List.of("포장공사"))))),
                new LicenseRestrictions.Group(2, List.of(new LicenseRestrictions.License("1468", "소프트웨어사업자(컴퓨터관련서비스사업)",
                        List.of(), List.of())))));
    }

    private G2bNoticeItem revision(String bidNtceNo, String ord, String kind, String title, String bidClseDt, String fileName) {
        return revision(bidNtceNo, ord, kind, title, bidClseDt, fileName, "50000000", "2025-06-17 09:00:00");
    }

    /** 차수·공고 종류·공고명·마감일·첨부·예산·공고일을 정한 행 */
    private G2bNoticeItem revision(String bidNtceNo, String ord, String kind, String title, String bidClseDt,
                                   String fileName, String budget, String bidNtceDt) {
        String fileUrl = fileName == null ? null : "https://www.g2b.go.kr/" + ord + "/" + fileName;
        return new G2bNoticeItem(
                bidNtceNo, ord, title, "국토교통부",
                "일반경쟁", "일반계약", budget, "서울특별시",
                bidNtceDt, null, bidClseDt, null,
                "https://www.g2b.go.kr/test", "N", kind, bidNtceDt,
                fileUrl,
                null, null, null, null, null, null, null, null, null,
                fileName,
                null, null, null, null, null, null, null, null, null,
                null, null, null
        );
    }

    private G2bNoticeItem createItem(String bidNtceNo) {
        return new G2bNoticeItem(
                bidNtceNo, "00", "테스트 공사 공고", "국토교통부",
                "일반경쟁", "일반계약", "50000000", "서울특별시",
                "2025-06-17 09:00:00", null, "2025-06-20 18:00:00", null,
                "https://www.g2b.go.kr/test", "N", "공사", "2025-06-17 09:00:00",
                null, null, null, null, null,
                null, null, null, null, null,
                null, null, null, null, null,
                null, null, null, null, null,
                null, null, null
        );
    }

    private G2bNoticeItem createItemWithClassification(String bidNtceNo, String mainCnsttyNm) {
        return new G2bNoticeItem(
                bidNtceNo, "00", "테스트 공사 공고", "국토교통부",
                "일반경쟁", "일반계약", "50000000", "서울특별시",
                "2025-06-17 09:00:00", null, "2025-06-20 18:00:00", null,
                "https://www.g2b.go.kr/test", "N", "공사", "2025-06-17 09:00:00",
                null, null, null, null, null,
                null, null, null, null, null,
                null, null, null, null, null,
                null, null, null, null, null,
                mainCnsttyNm, null, null
        );
    }

    private G2bNoticeItem createItemWithAttachment(String bidNtceNo) {
        return new G2bNoticeItem(
                bidNtceNo, "00", "첨부파일 포함 공고", "국토교통부",
                "일반경쟁", "일반계약", "50000000", "서울특별시",
                "2025-06-17 09:00:00", null, "2025-06-20 18:00:00", null,
                "https://www.g2b.go.kr/test", "N", "공사", "2025-06-17 09:00:00",
                "https://www.g2b.go.kr/file1.pdf",
                null, null, null, null, null, null, null, null, null,
                "입찰공고문.pdf",
                null, null, null, null, null, null, null, null, null,
                null, null, null
        );
    }
}
