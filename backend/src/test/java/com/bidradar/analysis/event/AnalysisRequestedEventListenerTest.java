package com.bidradar.analysis.event;

import com.bidradar.analysis.domain.AnalysisJobFailure;
import com.bidradar.analysis.service.AnalysisJobFailureRecorder;
import com.bidradar.analysis.service.AnalysisJobRunner;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class AnalysisRequestedEventListenerTest {

    @Mock
    AnalysisJobRunner analysisJobRunner;
    @Mock
    AnalysisJobFailureRecorder analysisJobFailureRecorder;
    @Mock
    TaskExecutor analysisTaskExecutor;
    @InjectMocks
    AnalysisRequestedEventListener listener;

    @Test
    @DisplayName("분석 스레드에서 작업 준비를 시작한다")
    void 분석_스레드에서_준비를_시작한다() {
        // given
        willAnswer(invocation -> {
            invocation.<Runnable>getArgument(0).run();
            return null;
        }).given(analysisTaskExecutor).execute(any());

        // when
        listener.handle(new AnalysisRequestedEvent(100L, 1L));

        // then
        verify(analysisJobRunner).run(100L, 1L);
        verify(analysisJobFailureRecorder, never()).failIfPending(any(), any());
    }

    @Test
    @DisplayName("대기열이 꽉 차 거절되면 작업을 바로 실패로 정리한다")
    void 대기열이_꽉_차면_바로_실패로_정리한다() {
        // given
        willThrow(new TaskRejectedException("queue full")).given(analysisTaskExecutor).execute(any());

        // when
        listener.handle(new AnalysisRequestedEvent(100L, 1L));

        // then
        verify(analysisJobFailureRecorder).failIfPending(100L, AnalysisJobFailure.QUEUE_FULL);
    }

    @Test
    @DisplayName("거절 뒤 실패 기록마저 실패해도 요청 스레드로 예외를 던지지 않는다")
    void 거절_뒤_기록이_실패해도_던지지_않는다() {
        // given
        willThrow(new TaskRejectedException("queue full")).given(analysisTaskExecutor).execute(any());
        willThrow(new IllegalStateException("DB 연결 끊김"))
                .given(analysisJobFailureRecorder).failIfPending(100L, AnalysisJobFailure.QUEUE_FULL);

        // when // then (예외 없이 끝난다)
        listener.handle(new AnalysisRequestedEvent(100L, 1L));
    }
}
