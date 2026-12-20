package com.bidradar.bid.service;

import com.bidradar.bid.domain.LicenseRestrictions;
import com.bidradar.bid.event.BidNoticesCollectedEvent;
import com.bidradar.bid.infra.G2bApiClient;
import com.bidradar.bid.infra.G2bApiException;
import com.bidradar.bid.infra.dto.G2bLicenseLimitItem;
import com.bidradar.bid.infra.dto.G2bNoticeItem;
import com.bidradar.bid.infra.dto.G2bRegionRestrictionItem;
import com.bidradar.bid.service.BidNoticeProcessor.ProcessResult;
import com.bidradar.code.service.CodeService;
import com.bidradar.config.G2bProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class BidCollectorServiceTest {

    private static final LocalDate DATE = LocalDate.of(2026, 7, 27);

    private final G2bApiClient g2bApiClient = mock(G2bApiClient.class);
    private final BidNoticeProcessor processor = mock(BidNoticeProcessor.class);
    private final CodeService codeService = mock(CodeService.class);
    private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
    private final BidCollectorService service = new BidCollectorService(
            g2bApiClient, processor, new G2bNoticeMapper(new ObjectMapper()), codeService, properties(), eventPublisher);

    private final G2bNoticeItem restricted = item("R1", "000");
    private final G2bNoticeItem unrestricted = item("R2", "000");

    @BeforeEach
    void setUp() {
        when(g2bApiClient.fetchConstructionNotices(DATE)).thenReturn(List.of(restricted));
        when(g2bApiClient.fetchServiceNotices(DATE)).thenReturn(List.of(unrestricted));
        when(g2bApiClient.fetchGoodsNotices(DATE)).thenReturn(List.of());
        when(processor.process(any(), any(), any())).thenReturn(ProcessResult.SAVED);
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
        verify(processor).process(eq(restricted), eq(new NoticeRestrictions("부산광역시", LicenseRestrictions.none())), any());
        verify(processor).process(eq(unrestricted), eq(new NoticeRestrictions("", LicenseRestrictions.none())), any());
    }

    @Test
    @DisplayName("참가가능지역을 받지 못하면 공고는 그대로 처리하고 지역 제한은 받지 못함(null)으로 넘긴다")
    void 참가가능지역을_받지_못하면_null로_넘긴다() {
        // given
        when(g2bApiClient.fetchRegionRestrictions(DATE)).thenThrow(new G2bApiException("오류"));

        // when
        boolean complete = service.collect(DATE);

        // then
        verify(g2bApiClient, times(3)).fetchRegionRestrictions(DATE);
        verify(processor).process(eq(restricted), eq(new NoticeRestrictions(null, LicenseRestrictions.none())), any());
        verify(processor).process(eq(unrestricted), eq(new NoticeRestrictions(null, LicenseRestrictions.none())), any());
        assertThat(complete).isFalse();
    }

    @Test
    @DisplayName("참가가능지역 조회가 한 번 실패해도 다시 시도해 받으면 지역 제한을 정상으로 넘긴다")
    void 참가가능지역_재시도에서_받으면_정상_처리() {
        // given
        when(g2bApiClient.fetchRegionRestrictions(DATE))
                .thenThrow(new G2bApiException("중복 행"))
                .thenReturn(List.of(new G2bRegionRestrictionItem("R1", "000", "1", "부산광역시")));

        // when
        boolean complete = service.collect(DATE);

        // then
        verify(g2bApiClient, times(2)).fetchRegionRestrictions(DATE);
        verify(processor).process(eq(restricted), eq(new NoticeRestrictions("부산광역시", LicenseRestrictions.none())), any());
        verify(processor).process(eq(unrestricted), eq(new NoticeRestrictions("", LicenseRestrictions.none())), any());
        assertThat(complete).isTrue();
    }

    @Test
    @DisplayName("면허제한 조회도 실패하면 다시 시도한다")
    void 면허제한도_재시도한다() {
        // given
        when(g2bApiClient.fetchRegionRestrictions(DATE)).thenReturn(List.of());
        when(g2bApiClient.fetchLicenseLimits(DATE))
                .thenThrow(new G2bApiException("중복 행"))
                .thenReturn(List.of());

        // when
        boolean complete = service.collect(DATE);

        // then
        verify(g2bApiClient, times(2)).fetchLicenseLimits(DATE);
        verify(processor).process(eq(restricted), eq(new NoticeRestrictions("", LicenseRestrictions.none())), any());
        assertThat(complete).isTrue();
    }

    @Test
    @DisplayName("참가가능지역과 면허제한을 모두 받으면 한 번씩만 조회하고 수집 완료(true)를 돌려준다")
    void 모두_받으면_완료() {
        // given
        when(g2bApiClient.fetchRegionRestrictions(DATE)).thenReturn(List.of());
        when(g2bApiClient.fetchLicenseLimits(DATE)).thenReturn(List.of());

        // when
        boolean complete = service.collect(DATE);

        // then
        verify(g2bApiClient).fetchRegionRestrictions(DATE);
        verify(g2bApiClient).fetchLicenseLimits(DATE);
        assertThat(complete).isTrue();
    }

    @Test
    @DisplayName("제한 정보를 모두 받아도 저장에 실패한 공고가 있으면 수집 미완료(false)를 돌려준다")
    void 저장_실패가_있으면_미완료() {
        // given
        when(g2bApiClient.fetchRegionRestrictions(DATE)).thenReturn(List.of());
        when(g2bApiClient.fetchLicenseLimits(DATE)).thenReturn(List.of());
        when(processor.process(eq(restricted), any(), any())).thenThrow(new IllegalStateException("저장 실패"));

        // when
        boolean complete = service.collect(DATE);

        // then
        verify(processor).process(eq(unrestricted), any(), any());
        assertThat(complete).isFalse();
    }

    @Test
    @DisplayName("저장이 모두 끝난 뒤 저장·갱신된 공고만 모아 재계산을 한 번 요청한다. 변화 없는 공고와 이전 차수 행은 빠진다")
    void 저장이_끝난_뒤_바뀐_공고만_모아_한_번_요청한다() {
        // given
        G2bNoticeItem revised = item("R3", "001");
        G2bNoticeItem previous = item("R3", "000");
        G2bNoticeItem unchanged = item("R4", "000");
        when(g2bApiClient.fetchGoodsNotices(DATE)).thenReturn(List.of(revised, previous, unchanged));
        when(processor.process(eq(revised), any(), any())).thenReturn(ProcessResult.REVISED);
        when(processor.process(eq(unrestricted), any(), any())).thenReturn(ProcessResult.UPDATED);
        when(processor.process(eq(unchanged), any(), any())).thenReturn(ProcessResult.SKIPPED);

        // when
        service.collect(DATE);

        // then
        InOrder inOrder = inOrder(processor, eventPublisher);
        inOrder.verify(processor, times(4)).process(any(), any(), any());
        inOrder.verify(eventPublisher).publishEvent(new BidNoticesCollectedEvent(DATE, List.of("R1", "R2", "R3")));
        verifyNoMoreInteractions(eventPublisher);
    }

    @Test
    @DisplayName("일부 공고 저장이 실패해도 저장된 공고는 재계산 요청에 들어간다")
    void 저장_실패가_있어도_저장된_공고는_요청한다() {
        // given
        when(processor.process(eq(restricted), any(), any())).thenThrow(new IllegalStateException("저장 실패"));

        // when
        service.collect(DATE);

        // then
        verify(eventPublisher).publishEvent(new BidNoticesCollectedEvent(DATE, List.of("R2")));
    }

    @Test
    @DisplayName("바뀐 공고가 없어도 빈 목록으로 한 번 요청한다 (재계산 쪽에서 0건으로 기록)")
    void 바뀐_공고가_없으면_빈_목록() {
        // given
        when(processor.process(any(), any(), any())).thenReturn(ProcessResult.SKIPPED);

        // when
        service.collect(DATE);

        // then
        verify(eventPublisher).publishEvent(new BidNoticesCollectedEvent(DATE, List.of()));
    }

    @Test
    @DisplayName("재계산이 오류를 내도 수집 결과(완료 여부)는 바뀌지 않는다")
    void 재계산_오류는_수집_결과에_영향이_없다() {
        // given
        when(g2bApiClient.fetchRegionRestrictions(DATE)).thenReturn(List.of());
        when(g2bApiClient.fetchLicenseLimits(DATE)).thenReturn(List.of());
        doThrow(new IllegalStateException("재계산 실패")).when(eventPublisher).publishEvent(any(Object.class));

        // when
        boolean complete = service.collect(DATE);

        // then
        assertThat(complete).isTrue();
    }

    @Test
    @DisplayName("공고 목록을 받지 못하면 예외를 던지고 아무 공고도 처리하지 않는다")
    void 공고_목록_실패면_예외() {
        // given
        when(g2bApiClient.fetchServiceNotices(DATE)).thenThrow(new G2bApiException("G2B 호출 실패"));

        // when & then
        assertThatThrownBy(() -> service.collect(DATE)).isInstanceOf(G2bApiException.class);
        verify(processor, never()).process(any(), any(), any());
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
        verify(processor).process(eq(reissued), eq(new NoticeRestrictions("", LicenseRestrictions.none())), any());
    }

    @Test
    @DisplayName("같은 공고가 차수별로 여러 행 오면, 처리 순서와 관계없이 최신 차수 행만 최신 차수의 지역과 함께 처리한다")
    void 여러_차수가_오면_최신_차수_행만_처리() {
        // given: 최신 차수 행이 먼저 와도 이전 차수 행은 처리하지 않는다
        G2bNoticeItem latest = item("R3", "001");
        G2bNoticeItem previous = item("R3", "000");
        when(g2bApiClient.fetchGoodsNotices(DATE)).thenReturn(List.of(latest, previous));
        when(g2bApiClient.fetchRegionRestrictions(DATE)).thenReturn(List.of(
                new G2bRegionRestrictionItem("R3", "000", "1", "부산광역시"),
                new G2bRegionRestrictionItem("R3", "001", "1", "경상남도")));

        // when
        boolean complete = service.collect(DATE);

        // then
        verify(processor).process(eq(latest), eq(new NoticeRestrictions("경상남도", LicenseRestrictions.none())), any());
        verify(processor, never()).process(eq(previous), any(), any());
        assertThat(complete).isTrue();
    }

    @Test
    @DisplayName("같은 날 최신 차수가 첨부 없이 오면 첨부가 있는 앞선 차수 행을 첨부 출처로 넘긴다")
    void 최신_차수에_첨부가_없으면_앞선_차수_첨부를_넘긴다() {
        // given
        G2bNoticeItem latest = item("R3", "001");
        G2bNoticeItem previous = item("R3", "000");
        when(previous.ntceSpecDocUrl1()).thenReturn("https://www.g2b.go.kr/000/공고문.pdf");
        when(previous.ntceSpecFileNm1()).thenReturn("공고문.pdf");
        when(g2bApiClient.fetchGoodsNotices(DATE)).thenReturn(List.of(previous, latest));

        // when
        service.collect(DATE);

        // then
        verify(processor).process(eq(latest), any(), eq(previous));
        verify(processor, never()).process(eq(previous), any(), any());
    }

    @Test
    @DisplayName("최신 차수에 첨부가 있으면 그 행을 첨부 출처로 넘긴다")
    void 최신_차수에_첨부가_있으면_그_행() {
        // given
        G2bNoticeItem latest = item("R3", "001");
        G2bNoticeItem previous = item("R3", "000");
        when(latest.ntceSpecDocUrl1()).thenReturn("https://www.g2b.go.kr/001/정정공고문.pdf");
        when(latest.ntceSpecFileNm1()).thenReturn("정정공고문.pdf");
        when(previous.ntceSpecDocUrl1()).thenReturn("https://www.g2b.go.kr/000/공고문.pdf");
        when(previous.ntceSpecFileNm1()).thenReturn("공고문.pdf");
        when(g2bApiClient.fetchGoodsNotices(DATE)).thenReturn(List.of(previous, latest));

        // when
        service.collect(DATE);

        // then
        verify(processor).process(eq(latest), any(), eq(latest));
    }

    @Test
    @DisplayName("면허제한을 받으면 공고 목록의 최신 차수 기준으로 넘기고, 행이 없는 공고는 제한 없음으로 넘긴다")
    void 면허제한을_받으면_공고별로_넘긴다() {
        // given
        when(g2bApiClient.fetchRegionRestrictions(DATE)).thenReturn(List.of());
        when(g2bApiClient.fetchLicenseLimits(DATE)).thenReturn(List.of(
                new G2bLicenseLimitItem("R1", "000", "1", "1", "소프트웨어사업자(컴퓨터관련서비스사업)/1468", "", "")));

        // when
        service.collect(DATE);

        // then
        LicenseRestrictions expected = new LicenseRestrictions(List.of(new LicenseRestrictions.Group(1, List.of(
                new LicenseRestrictions.License("1468", "소프트웨어사업자(컴퓨터관련서비스사업)", List.of(), List.of())))));
        verify(processor).process(eq(restricted), eq(new NoticeRestrictions("", expected)), any());
        verify(processor).process(eq(unrestricted), eq(new NoticeRestrictions("", LicenseRestrictions.none())), any());
    }

    @Test
    @DisplayName("면허제한 조회만 실패하면 면허제한은 받지 못함(null)으로, 참가가능지역은 그대로 넘긴다")
    void 면허제한만_실패하면_지역은_그대로() {
        // given
        when(g2bApiClient.fetchRegionRestrictions(DATE)).thenReturn(List.of(
                new G2bRegionRestrictionItem("R1", "000", "1", "부산광역시")));
        when(g2bApiClient.fetchLicenseLimits(DATE)).thenThrow(new G2bApiException("오류"));

        // when
        service.collect(DATE);

        // then
        verify(g2bApiClient, times(3)).fetchLicenseLimits(DATE);
        verify(processor).process(eq(restricted), eq(new NoticeRestrictions("부산광역시", null)), any());
        verify(processor).process(eq(unrestricted), eq(new NoticeRestrictions("", null)), any());
    }

    @Test
    @DisplayName("공고 목록의 최신 차수에 면허제한 행이 없으면 이전 차수의 제한이 남지 않고 제한 없음으로 넘긴다")
    void 최신_차수에서_면허제한이_풀리면_제한_없음() {
        // given
        G2bNoticeItem reissued = item("R3", "001");
        when(g2bApiClient.fetchGoodsNotices(DATE)).thenReturn(List.of(reissued));
        when(g2bApiClient.fetchRegionRestrictions(DATE)).thenReturn(List.of());
        when(g2bApiClient.fetchLicenseLimits(DATE)).thenReturn(List.of(
                new G2bLicenseLimitItem("R3", "000", "1", "1", "전기공사업/0037", "", "")));

        // when
        service.collect(DATE);

        // then
        verify(processor).process(eq(reissued), eq(new NoticeRestrictions("", LicenseRestrictions.none())), any());
    }

    @Test
    @DisplayName("받은 면허와 허용 업종을 회사가 고를 면허 후보에 추가한다")
    void 받은_면허와_허용업종을_후보에_추가한다() {
        // given
        when(g2bApiClient.fetchRegionRestrictions(DATE)).thenReturn(List.of());
        when(g2bApiClient.fetchLicenseLimits(DATE)).thenReturn(List.of(
                new G2bLicenseLimitItem("R1", "000", "1", "1", "조경식재ㆍ시설물공사업/4993",
                        "[지반조성ㆍ포장공사업/4989]", ""),
                new G2bLicenseLimitItem("R2", "000", "1", "1", "전기공사업/0037", "", "")));

        // when
        service.collect(DATE);

        // then
        verify(codeService).registerLicenseCodes(Map.of(
                "4993", "조경식재ㆍ시설물공사업", "4989", "지반조성ㆍ포장공사업", "0037", "전기공사업"));
    }

    @Test
    @DisplayName("면허제한 조회에 실패하면 면허 후보를 건드리지 않는다")
    void 면허제한_조회_실패면_후보를_건드리지_않는다() {
        // given
        when(g2bApiClient.fetchRegionRestrictions(DATE)).thenReturn(List.of());
        when(g2bApiClient.fetchLicenseLimits(DATE)).thenThrow(new G2bApiException("오류"));

        // when
        service.collect(DATE);

        // then
        verifyNoInteractions(codeService);
    }

    @Test
    @DisplayName("면허 후보 추가가 실패해도 공고는 평소대로 처리한다")
    void 후보_추가가_실패해도_공고는_처리한다() {
        // given
        when(g2bApiClient.fetchRegionRestrictions(DATE)).thenReturn(List.of());
        when(g2bApiClient.fetchLicenseLimits(DATE)).thenReturn(List.of(
                new G2bLicenseLimitItem("R1", "000", "1", "1", "전기공사업/0037", "", "")));
        when(codeService.registerLicenseCodes(any())).thenThrow(new RuntimeException("DB 오류"));

        // when
        service.collect(DATE);

        // then
        verify(processor).process(eq(restricted), any(), any());
        verify(processor).process(eq(unrestricted), any(), any());
    }

    /** 재시도 사이에 기다리지 않는다 */
    private static G2bProperties properties() {
        G2bProperties properties = new G2bProperties();
        properties.setRestrictionMaxAttempts(3);
        properties.setRestrictionRetryDelay(Duration.ZERO);
        return properties;
    }

    private static G2bNoticeItem item(String bidNtceNo, String bidNtceOrd) {
        G2bNoticeItem item = mock(G2bNoticeItem.class);
        when(item.bidNtceNo()).thenReturn(bidNtceNo);
        when(item.bidNtceOrd()).thenReturn(bidNtceOrd);
        return item;
    }
}
