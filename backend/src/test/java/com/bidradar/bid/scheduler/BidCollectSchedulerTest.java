package com.bidradar.bid.scheduler;

import com.bidradar.bid.infra.G2bApiException;
import com.bidradar.bid.service.BidCollectorService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BidCollectSchedulerTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final LocalDate TODAY = LocalDate.of(2026, 7, 28);
    private static final LocalDate YESTERDAY = TODAY.minusDays(1);

    private final BidCollectorService collectorService = mock(BidCollectorService.class);
    private final MutableClock clock = new MutableClock(at(TODAY, 0));
    private final BidCollectScheduler scheduler = new BidCollectScheduler(collectorService, clock);

    @Test
    @DisplayName("그날 첫 실행은 전날을 먼저 수집하고 그다음 오늘을 수집한다")
    void 첫_실행은_전날_다음_오늘() {
        // given
        when(collectorService.collect(any())).thenReturn(true);

        // when
        scheduler.collect();

        // then
        InOrder order = inOrder(collectorService);
        order.verify(collectorService).collect(YESTERDAY);
        order.verify(collectorService).collect(TODAY);
    }

    @Test
    @DisplayName("전날 수집을 마친 뒤 같은 날 실행은 오늘만 수집한다")
    void 같은_날_두번째_실행은_오늘만() {
        // given
        when(collectorService.collect(any())).thenReturn(true);
        scheduler.collect();

        // when
        clock.set(at(TODAY, 1));
        scheduler.collect();

        // then
        verify(collectorService, times(1)).collect(YESTERDAY);
        verify(collectorService, times(2)).collect(TODAY);
    }

    @Test
    @DisplayName("전날 수집이 실패해도 오늘은 수집하고, 다음 실행에서 전날을 다시 수집한다")
    void 전날_실패면_오늘은_수집하고_다음에_재시도() {
        // given
        when(collectorService.collect(YESTERDAY)).thenThrow(new G2bApiException("G2B 호출 실패")).thenReturn(true);
        when(collectorService.collect(TODAY)).thenReturn(true);
        scheduler.collect();

        // when
        clock.set(at(TODAY, 1));
        scheduler.collect();
        clock.set(at(TODAY, 2));
        scheduler.collect();

        // then
        verify(collectorService, times(2)).collect(YESTERDAY);
        verify(collectorService, times(3)).collect(TODAY);
    }

    @Test
    @DisplayName("전날 수집에서 참가가능지역·면허제한을 다 받지 못하면 다음 실행에서 전날을 다시 수집한다")
    void 전날_제한정보_미수집이면_다음에_재시도() {
        // given
        when(collectorService.collect(YESTERDAY)).thenReturn(false).thenReturn(true);
        when(collectorService.collect(TODAY)).thenReturn(true);
        scheduler.collect();

        // when
        clock.set(at(TODAY, 1));
        scheduler.collect();
        clock.set(at(TODAY, 2));
        scheduler.collect();

        // then
        verify(collectorService, times(2)).collect(YESTERDAY);
    }

    @Test
    @DisplayName("날짜가 바뀌면 그날의 전날을 다시 수집한다")
    void 날짜가_바뀌면_다시_전날부터() {
        // given
        when(collectorService.collect(any())).thenReturn(true);
        scheduler.collect();

        // when
        clock.set(at(TODAY.plusDays(1), 0));
        scheduler.collect();

        // then: 다음 날의 전날은 TODAY라 TODAY를 오늘 수집과 전날 재수집으로 두 번 받는다
        InOrder order = inOrder(collectorService);
        order.verify(collectorService).collect(YESTERDAY);
        order.verify(collectorService, times(2)).collect(TODAY);
        order.verify(collectorService).collect(TODAY.plusDays(1));
    }

    @Test
    @DisplayName("오늘 수집이 실패해도 예외가 예약 작업 밖으로 나가지 않고, 전날 수집 완료는 유지된다")
    void 오늘_수집_실패는_밖으로_나가지_않는다() {
        // given
        when(collectorService.collect(YESTERDAY)).thenReturn(true);
        when(collectorService.collect(TODAY)).thenThrow(new G2bApiException("G2B 호출 실패"));

        // when, then
        assertThatCode(scheduler::collect).doesNotThrowAnyException();
        clock.set(at(TODAY, 1));
        assertThatCode(scheduler::collect).doesNotThrowAnyException();
        verify(collectorService, times(1)).collect(YESTERDAY);
    }

    @Test
    @DisplayName("한국 시간 기준으로 날짜를 정한다 (UTC로는 전날인 00시대에도 오늘로 본다)")
    void 한국_시간_기준() {
        // given: 한국 00:30 = UTC 전날 15:30
        when(collectorService.collect(any())).thenReturn(true);
        clock.set(ZonedDateTime.of(TODAY.atTime(0, 30), KST).toInstant());

        // when
        scheduler.collect();

        // then
        verify(collectorService).collect(TODAY);
        verify(collectorService, never()).collect(YESTERDAY.minusDays(1));
    }

    private static Instant at(LocalDate date, int hour) {
        return ZonedDateTime.of(date.atTime(hour, 0), KST).toInstant();
    }

    /** 실행마다 시각을 바꿔 가며 확인하기 위한 시계 */
    private static final class MutableClock extends Clock {
        private Instant instant;

        MutableClock(Instant instant) {
            this.instant = instant;
        }

        void set(Instant instant) {
            this.instant = instant;
        }

        @Override
        public ZoneId getZone() {
            return KST;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
