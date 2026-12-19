package com.bidradar.analysis.service;

import com.bidradar.analysis.domain.AnalysisJobFailure;
import com.bidradar.analysis.repository.AnalysisJobRepository;
import com.bidradar.config.AnalysisProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

/**
 * Spring Boot 쪽에서 작업을 실패로 정리한다. 모든 갱신은 현재 상태를 조건으로 해, AI Worker가 진행 중이거나 끝낸 결과를 덮어쓰지 않는다.
 * REQUIRES_NEW: 커밋 직후(AFTER_COMMIT) 콜백에서도 호출되므로 항상 독립된 트랜잭션으로 커밋한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AnalysisJobFailureRecorder {

    private final AnalysisJobRepository analysisJobRepository;
    private final AnalysisProperties analysisProperties;
    private final Clock clock;

    /** @return AI Worker가 아직 가져가지 않아 실패로 바꿨으면 true */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean failIfPending(Long analysisJobId, AnalysisJobFailure failure) {
        boolean failed = analysisJobRepository.failIfPending(analysisJobId, failure.getMessage(), Instant.now(clock)) == 1;
        if (!failed) {
            log.info("이미 분석이 시작됐거나 끝난 작업이라 실패 처리하지 않음: analysisJobId={}, reason={}", analysisJobId, failure);
        }
        return failed;
    }

    /** @return 실패로 바꾼 작업 수 */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int failStale() {
        Instant now = Instant.now(clock);
        return analysisJobRepository.failStale(
                now.minus(analysisProperties.staleAfter()), AnalysisJobFailure.TIMED_OUT.getMessage(), now);
    }
}
