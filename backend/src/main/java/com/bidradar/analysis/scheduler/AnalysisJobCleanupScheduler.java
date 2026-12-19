package com.bidradar.analysis.scheduler;

import com.bidradar.analysis.service.AnalysisJobFailureRecorder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 서버 재시작이나 AI Worker 중단으로 끝나지 못한 작업을 실패로 바꿔, 사용자가 다시 요청할 수 있게 한다. */
@Slf4j
@Component
@RequiredArgsConstructor
public class AnalysisJobCleanupScheduler {

    private final AnalysisJobFailureRecorder analysisJobFailureRecorder;

    @Scheduled(fixedDelayString = "${app.analysis.cleanup-interval}")
    public void cleanup() {
        try {
            int failed = analysisJobFailureRecorder.failStale();
            if (failed > 0) {
                log.warn("제한 시간 안에 끝나지 않은 분석 작업을 실패 처리: count={}", failed);
            }
        } catch (Exception e) {
            log.error("멈춘 분석 작업 정리 실패", e);
        }
    }
}
