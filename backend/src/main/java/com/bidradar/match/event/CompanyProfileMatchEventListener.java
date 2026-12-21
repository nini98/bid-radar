package com.bidradar.match.event;

import com.bidradar.match.domain.MatchCalculationStatusType;
import com.bidradar.match.service.CompanyMatchRecalculator;
import com.bidradar.match.service.MatchCalculationStatusCoordinator;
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
public class CompanyProfileMatchEventListener {

    private final CompanyMatchRecalculator companyMatchRecalculator;
    private final MatchCalculationStatusCoordinator matchCalculationStatusCoordinator;
    private final TaskExecutor matchTaskExecutor;

    /**
     * {@code @Async}는 스레드풀 제출을 프록시 뒤에서 대신 해줘, 큐 포화로 제출 자체가 거부되면
     * 우리 코드가 그 실패를 잡을 방법이 없다. 여기서는 직접 제출해 거부를 감지하고 즉시 FAILED로 기록한다.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handle(MatchRecalculationRequestedEvent event) {
        try {
            matchTaskExecutor.execute(() -> companyMatchRecalculator.recalculate(event.companyId(), event.lockToken()));
        } catch (TaskRejectedException e) {
            log.error("재계산 작업 제출이 거부됨(스레드풀 포화): companyId={}", event.companyId(), e);
            matchCalculationStatusCoordinator.finish(event.companyId(), event.lockToken(), MatchCalculationStatusType.FAILED);
        }
    }
}
