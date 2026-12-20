package com.bidradar.match.event;

import com.bidradar.match.domain.MatchCalculationStatusType;
import com.bidradar.match.service.CompanyMatchRecalculator;
import com.bidradar.match.service.MatchCalculationStatusCoordinator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** 회사 단위 재계산 자체는 {@code CompanyMatchRecalculatorTest}에서 검증한다. 여기서는 제출과 거부만 본다 */
@ExtendWith(MockitoExtension.class)
class CompanyProfileMatchEventListenerTest {

    private static final String TOKEN = "test-token";

    @Mock
    CompanyMatchRecalculator companyMatchRecalculator;
    @Mock
    MatchCalculationStatusCoordinator matchCalculationStatusCoordinator;
    @Mock
    TaskExecutor matchTaskExecutor;

    @InjectMocks
    CompanyProfileMatchEventListener listener;

    @Test
    @DisplayName("재계산 요청을 스레드풀에 제출해 그 회사의 재계산을 실행한다")
    void 제출된_작업이_회사_재계산을_실행한다() {
        // given
        doAnswer(invocation -> {
            Runnable task = invocation.getArgument(0);
            task.run();
            return null;
        }).when(matchTaskExecutor).execute(any());

        // when
        listener.handle(new MatchRecalculationRequestedEvent(1L, TOKEN));

        // then
        verify(companyMatchRecalculator).recalculate(1L, TOKEN);
        verify(matchCalculationStatusCoordinator, never()).finish(any(), any(), any());
    }

    @Test
    @DisplayName("스레드풀 포화로 작업 제출이 거부되면 계산은 시작조차 되지 않고 즉시 FAILED로 기록된다")
    void 작업제출이_거부되면_즉시_FAILED로_기록한다() {
        // given
        doThrow(new TaskRejectedException("풀 포화")).when(matchTaskExecutor).execute(any());

        // when
        listener.handle(new MatchRecalculationRequestedEvent(1L, TOKEN));

        // then
        verify(companyMatchRecalculator, never()).recalculate(any(), any());
        verify(matchCalculationStatusCoordinator).finish(1L, TOKEN, MatchCalculationStatusType.FAILED);
    }
}
