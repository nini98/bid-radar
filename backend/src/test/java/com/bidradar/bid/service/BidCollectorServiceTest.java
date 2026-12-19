package com.bidradar.bid.service;

import com.bidradar.bid.infra.G2bApiClient;
import com.bidradar.bid.infra.G2bApiException;
import com.bidradar.bid.infra.dto.G2bNoticeItem;
import com.bidradar.bid.infra.dto.G2bRegionRestrictionItem;
import com.bidradar.bid.service.BidNoticeProcessor.ProcessResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BidCollectorServiceTest {

    private static final LocalDate DATE = LocalDate.of(2026, 7, 27);

    private final G2bApiClient g2bApiClient = mock(G2bApiClient.class);
    private final BidNoticeProcessor processor = mock(BidNoticeProcessor.class);
    private final BidCollectorService service =
            new BidCollectorService(g2bApiClient, processor, new G2bNoticeMapper(new ObjectMapper()));

    private final G2bNoticeItem restricted = item("R1", "000");
    private final G2bNoticeItem unrestricted = item("R2", "000");

    @BeforeEach
    void setUp() {
        when(g2bApiClient.fetchConstructionNotices(DATE)).thenReturn(List.of(restricted));
        when(g2bApiClient.fetchServiceNotices(DATE)).thenReturn(List.of(unrestricted));
        when(g2bApiClient.fetchGoodsNotices(DATE)).thenReturn(List.of());
        when(processor.process(any(), any())).thenReturn(ProcessResult.SAVED);
    }

    @Test
    @DisplayName("참가가능지역을 받으면 제한 있는 공고는 지역 목록, 행이 없는 공고는 제한 없음(빈 문자열)으로 처리한다")
    void 참가가능지역을_받으면_공고별로_넘긴다() {
        // given
        when(g2bApiClient.fetchRegionRestrictions(DATE)).thenReturn(List.of(
                new G2bRegionRestrictionItem("R1", "000", "1", "부산광역시")));

        // when
        service.collect(DATE);

        // then
        verify(processor).process(restricted, "부산광역시");
        verify(processor).process(unrestricted, "");
    }

    @Test
    @DisplayName("참가가능지역을 받지 못하면 공고는 그대로 처리하고 지역 제한은 받지 못함(null)으로 넘긴다")
    void 참가가능지역을_받지_못하면_null로_넘긴다() {
        // given
        when(g2bApiClient.fetchRegionRestrictions(DATE)).thenThrow(new G2bApiException("오류"));

        // when
        service.collect(DATE);

        // then
        verify(processor).process(eq(restricted), isNull());
        verify(processor).process(eq(unrestricted), isNull());
    }

    @Test
    @DisplayName("참가가능지역은 공고 목록을 받은 뒤에 조회한다")
    void 공고_목록을_받은_뒤에_지역을_조회한다() {
        // given
        when(g2bApiClient.fetchRegionRestrictions(DATE)).thenReturn(List.of());

        // when
        service.collect(DATE);

        // then
        InOrder order = inOrder(g2bApiClient);
        order.verify(g2bApiClient).fetchGoodsNotices(DATE);
        order.verify(g2bApiClient).fetchRegionRestrictions(DATE);
    }

    @Test
    @DisplayName("공고 목록의 최신 차수에 지역 행이 없으면 이전 차수의 제한이 남지 않고 제한 없음으로 처리한다")
    void 최신_차수에서_제한이_풀리면_제한_없음() {
        // given: 000차는 부산 제한, 001차에서 제한이 풀려 지역 행은 000차만 있다
        G2bNoticeItem reissued = item("R3", "001");
        when(g2bApiClient.fetchGoodsNotices(DATE)).thenReturn(List.of(reissued));
        when(g2bApiClient.fetchRegionRestrictions(DATE)).thenReturn(List.of(
                new G2bRegionRestrictionItem("R3", "000", "1", "부산광역시")));

        // when
        service.collect(DATE);

        // then
        verify(processor).process(reissued, "");
    }

    @Test
    @DisplayName("같은 공고가 차수별로 여러 행 오면, 처리 순서와 관계없이 모든 행에 최신 차수의 지역을 넘긴다")
    void 여러_차수가_오면_모두_최신_차수의_지역() {
        // given: 최신 차수 행이 먼저 와도 이전 차수 행이 나중에 덮어쓰지 않아야 한다
        G2bNoticeItem latest = item("R3", "001");
        G2bNoticeItem previous = item("R3", "000");
        when(g2bApiClient.fetchGoodsNotices(DATE)).thenReturn(List.of(latest, previous));
        when(g2bApiClient.fetchRegionRestrictions(DATE)).thenReturn(List.of(
                new G2bRegionRestrictionItem("R3", "000", "1", "부산광역시"),
                new G2bRegionRestrictionItem("R3", "001", "1", "경상남도")));

        // when
        service.collect(DATE);

        // then
        verify(processor).process(latest, "경상남도");
        verify(processor).process(previous, "경상남도");
    }

    private static G2bNoticeItem item(String bidNtceNo, String bidNtceOrd) {
        G2bNoticeItem item = mock(G2bNoticeItem.class);
        when(item.bidNtceNo()).thenReturn(bidNtceNo);
        when(item.bidNtceOrd()).thenReturn(bidNtceOrd);
        return item;
    }
}
