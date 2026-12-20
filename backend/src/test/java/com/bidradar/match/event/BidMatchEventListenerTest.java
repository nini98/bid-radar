package com.bidradar.match.event;

import com.bidradar.auth.domain.User;
import com.bidradar.bid.domain.BidNotice;
import com.bidradar.bid.event.BidNoticesCollectedEvent;
import com.bidradar.bid.repository.BidNoticeRepository;
import com.bidradar.bid.service.command.BidNoticeCreateCommand;
import com.bidradar.company.domain.Company;
import com.bidradar.company.repository.CompanyRepository;
import com.bidradar.match.service.MatchCalculationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BidMatchEventListenerTest {

    private static final LocalDate DATE = LocalDate.of(2026, 7, 27);

    @Mock
    BidNoticeRepository bidNoticeRepository;
    @Mock
    CompanyRepository companyRepository;
    @Mock
    MatchCalculationService matchCalculationService;
    @Spy
    Clock clock = Clock.systemDefaultZone();

    @InjectMocks
    BidMatchEventListener listener;

    private final BidNotice bid1 = bid("EXT-1", false);
    private final BidNotice bid2 = bid("EXT-2", false);
    private final Company companyA = Company.create(User.create("a@bidradar.com", "hash", "회사A"), "회사A");
    private final Company companyB = Company.create(User.create("b@bidradar.com", "hash", "회사B"), "회사B");

    @Test
    @DisplayName("받은 공고 전체를 모든 회사에 대해 차례로 계산한다")
    void 받은_공고를_모든_회사에_대해_계산한다() {
        // given
        when(companyRepository.findAll()).thenReturn(List.of(companyA, companyB));
        when(bidNoticeRepository.findByExternalNoticeIdIn(List.of("EXT-1", "EXT-2"))).thenReturn(List.of(bid1, bid2));

        // when
        listener.handle(new BidNoticesCollectedEvent(DATE, List.of("EXT-1", "EXT-2")));

        // then
        verify(matchCalculationService).calculateAndSave(bid1, companyA);
        verify(matchCalculationService).calculateAndSave(bid1, companyB);
        verify(matchCalculationService).calculateAndSave(bid2, companyA);
        verify(matchCalculationService).calculateAndSave(bid2, companyB);
        verify(companyRepository, times(1)).findAll();
    }

    @Test
    @DisplayName("취소된 공고는 계산하지 않는다")
    void 취소된_공고는_계산하지_않는다() {
        // given
        BidNotice canceled = bid("EXT-3", true);
        when(companyRepository.findAll()).thenReturn(List.of(companyA));
        when(bidNoticeRepository.findByExternalNoticeIdIn(any())).thenReturn(List.of(bid1, canceled));

        // when
        listener.handle(new BidNoticesCollectedEvent(DATE, List.of("EXT-1", "EXT-3")));

        // then
        verify(matchCalculationService).calculateAndSave(bid1, companyA);
        verify(matchCalculationService, never()).calculateAndSave(eq(canceled), any());
    }

    @Test
    @DisplayName("한 조합이 실패하면 그 조합만 FAILED로 기록하고 나머지는 계속 계산한다")
    void 한_조합이_실패해도_나머지는_계속한다() {
        // given
        when(companyRepository.findAll()).thenReturn(List.of(companyA, companyB));
        when(bidNoticeRepository.findByExternalNoticeIdIn(any())).thenReturn(List.of(bid1, bid2));
        doThrow(new RuntimeException("계산 실패")).when(matchCalculationService).calculateAndSave(bid1, companyA);

        // when
        listener.handle(new BidNoticesCollectedEvent(DATE, List.of("EXT-1", "EXT-2")));

        // then
        verify(matchCalculationService).markFailed(eq(bid1), eq(companyA), any(), any());
        verify(matchCalculationService).calculateAndSave(bid1, companyB);
        verify(matchCalculationService).calculateAndSave(bid2, companyA);
        verify(matchCalculationService).calculateAndSave(bid2, companyB);
        verify(matchCalculationService, times(1)).markFailed(any(), any(), any(), any());
    }

    @Test
    @DisplayName("실패 기록 저장까지 실패해도 다음 조합은 계속 계산한다")
    void 실패_기록이_실패해도_계속한다() {
        // given
        when(companyRepository.findAll()).thenReturn(List.of(companyA, companyB));
        when(bidNoticeRepository.findByExternalNoticeIdIn(any())).thenReturn(List.of(bid1));
        doThrow(new RuntimeException("계산 실패")).when(matchCalculationService).calculateAndSave(bid1, companyA);
        doThrow(new RuntimeException("저장 실패")).when(matchCalculationService).markFailed(eq(bid1), eq(companyA), any(), any());

        // when
        listener.handle(new BidNoticesCollectedEvent(DATE, List.of("EXT-1")));

        // then
        verify(matchCalculationService).calculateAndSave(bid1, companyB);
    }

    @Test
    @DisplayName("받은 공고가 없으면 회사도 공고도 조회하지 않는다")
    void 받은_공고가_없으면_아무것도_하지_않는다() {
        // when
        listener.handle(new BidNoticesCollectedEvent(DATE, List.of()));

        // then
        verifyNoInteractions(companyRepository, bidNoticeRepository, matchCalculationService);
    }

    @Test
    @DisplayName("회사가 없으면 공고를 조회하지 않고 건너뛴다")
    void 회사가_없으면_건너뛴다() {
        // given
        when(companyRepository.findAll()).thenReturn(List.of());

        // when
        listener.handle(new BidNoticesCollectedEvent(DATE, List.of("EXT-1")));

        // then
        verifyNoInteractions(bidNoticeRepository, matchCalculationService);
    }

    @Test
    @DisplayName("회사 목록 조회가 실패해도 예외가 수집으로 넘어가지 않는다")
    void 회사_목록_조회_실패는_넘기지_않는다() {
        // given
        when(companyRepository.findAll()).thenThrow(new RuntimeException("DB 오류"));

        // when // then
        assertThatCode(() -> listener.handle(new BidNoticesCollectedEvent(DATE, List.of("EXT-1"))))
                .doesNotThrowAnyException();
        verifyNoInteractions(matchCalculationService);
    }

    @Test
    @DisplayName("공고가 많으면 나눠서 읽고, 같은 공고번호가 두 번 와도 한 번만 읽는다")
    void 공고가_많으면_나눠서_읽는다() {
        // given
        when(companyRepository.findAll()).thenReturn(List.of(companyA));
        when(bidNoticeRepository.findByExternalNoticeIdIn(anyCollection())).thenReturn(List.of());
        List<String> ids = new java.util.ArrayList<>(IntStream.range(0, 1200).mapToObj(i -> "EXT-" + i).toList());
        ids.add("EXT-0");

        // when
        listener.handle(new BidNoticesCollectedEvent(DATE, ids));

        // then: 500·500·200 (중복 제외 1,200건)
        verify(bidNoticeRepository, times(3)).findByExternalNoticeIdIn(anyCollection());
    }

    private static BidNotice bid(String externalId, boolean canceled) {
        return BidNotice.create(new BidNoticeCreateCommand(
                externalId, "G2B", "테스트 공고", null, null, null, null, null, null, null,
                null, null, null, null, null, null, 0, canceled));
    }
}
