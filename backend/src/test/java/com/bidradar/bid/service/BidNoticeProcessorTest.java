package com.bidradar.bid.service;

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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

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
        processor.process(item, null);

        // then
        assertThat(bidNoticeRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("공고를 신규 저장하면 BidNoticeCollectedEvent가 발행된다")
    void 공고를_신규저장하면_이벤트가_발행된다() {
        // given
        G2bNoticeItem item = createItem("20250001");

        // when
        processor.process(item, null);

        // then
        assertThat(events.stream(BidNoticeCollectedEvent.class)).hasSize(1);
    }

    @Test
    @DisplayName("같은 공고를 두 번 처리해도 중복 저장되지 않는다")
    void 같은_공고를_두번_처리해도_중복저장되지않는다() {
        // given
        G2bNoticeItem item = createItem("20250001");

        // when
        processor.process(item, null);
        processor.process(item, null);

        // then
        assertThat(bidNoticeRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("중복 공고는 이벤트가 다시 발행되지 않는다")
    void 중복_공고는_이벤트가_다시_발행되지_않는다() {
        // given
        G2bNoticeItem item = createItem("20250001");
        processor.process(item, null);

        // when
        processor.process(item, null);

        // then
        assertThat(events.stream(BidNoticeCollectedEvent.class)).hasSize(1);
    }

    @Test
    @DisplayName("첨부파일이 있는 공고를 처리하면 첨부파일도 함께 저장된다")
    void 첨부파일이_있는_공고를_처리하면_첨부파일도_저장된다() {
        // given
        G2bNoticeItem item = createItemWithAttachment("20250002");

        // when
        processor.process(item, null);

        // then
        assertThat(bidNoticeRepository.count()).isEqualTo(1);
        assertThat(bidAttachmentRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("새 공고는 참가 가능 지역을 담아 저장한다")
    void 새_공고는_참가가능지역을_담아_저장한다() {
        // when
        ProcessResult result = processor.process(createItem("20250001"), "부산광역시");

        // then
        assertThat(result).isEqualTo(ProcessResult.SAVED);
        assertThat(bidNoticeRepository.findByExternalNoticeId("20250001").orElseThrow().getRegionRestriction())
                .isEqualTo("부산광역시");
    }

    @Test
    @DisplayName("이미 있는 공고에 참가 가능 지역이 새로 들어오면 채우고 다시 계산하도록 이벤트를 발행한다")
    void 기존_공고에_지역제한이_들어오면_갱신하고_이벤트를_발행한다() {
        // given
        processor.process(createItem("20250001"), null);

        // when
        ProcessResult result = processor.process(createItem("20250001"), "");

        // then
        assertThat(result).isEqualTo(ProcessResult.UPDATED);
        assertThat(bidNoticeRepository.findByExternalNoticeId("20250001").orElseThrow().getRegionRestriction()).isEmpty();
        assertThat(events.stream(BidNoticeCollectedEvent.class)).hasSize(2);
    }

    @Test
    @DisplayName("참가 가능 지역이 같으면 갱신도 재계산도 하지 않는다")
    void 지역제한이_같으면_재계산하지_않는다() {
        // given
        processor.process(createItem("20250001"), "부산광역시");

        // when
        ProcessResult result = processor.process(createItem("20250001"), "부산광역시");

        // then
        assertThat(result).isEqualTo(ProcessResult.SKIPPED);
        assertThat(events.stream(BidNoticeCollectedEvent.class)).hasSize(1);
    }

    @Test
    @DisplayName("이번에 참가 가능 지역을 받지 못했으면(null) 이미 저장된 값을 지우지 않는다")
    void 지역제한을_받지_못하면_기존값을_유지한다() {
        // given
        processor.process(createItem("20250001"), "부산광역시");

        // when
        ProcessResult result = processor.process(createItem("20250001"), null);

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
        processor.process(createItem("20250001"), longList);

        // then
        bidNoticeRepository.flush();
        assertThat(bidNoticeRepository.findByExternalNoticeId("20250001").orElseThrow().getRegionRestriction())
                .isEqualTo(longList);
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
