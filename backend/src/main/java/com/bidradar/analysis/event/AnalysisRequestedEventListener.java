package com.bidradar.analysis.event;

import com.bidradar.analysis.domain.AnalysisJobFailure;
import com.bidradar.analysis.service.AnalysisJobFailureRecorder;
import com.bidradar.analysis.service.AnalysisJobRunner;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Slf4j
@Component
@RequiredArgsConstructor
public class AnalysisRequestedEventListener {

    private final AnalysisJobRunner analysisJobRunner;
    private final AnalysisJobFailureRecorder analysisJobFailureRecorder;
    private final TaskExecutor analysisTaskExecutor;

    /**
     * 작업과 대상 파일이 커밋된 뒤에 시작해야 분석 스레드가 둘 다 읽을 수 있다.
     * {@code @Async} 대신 직접 제출해야 대기열이 꽉 찼을 때 거절을 잡아 작업을 바로 실패로 바꿀 수 있다 (BidMatchEventListener와 같은 이유).
     * 이 메서드는 요청 스레드에서 돌기 때문에 여기서 던진 예외는 사용자 응답을 깨뜨린다. 그래서 거절 처리까지 모두 흡수한다.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handle(AnalysisRequestedEvent event) {
        try {
            analysisTaskExecutor.execute(() -> analysisJobRunner.run(event.analysisJobId(), event.bidNoticeId()));
        } catch (TaskRejectedException e) {
            log.error("분석 작업 제출이 거부됨(스레드풀 포화): analysisJobId={}", event.analysisJobId(), e);
            try {
                analysisJobFailureRecorder.failIfPending(event.analysisJobId(), AnalysisJobFailure.QUEUE_FULL);
            } catch (Exception saveException) {
                log.error("제출 거부 실패 기록도 실패: analysisJobId={}", event.analysisJobId(), saveException);
            }
        }
    }
}
