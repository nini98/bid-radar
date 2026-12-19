package com.bidradar.analysis.domain;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Spring Boot가 작업을 실패로 정리할 때 남기는 이유. 화면에 그대로 보인다. */
@Getter
@RequiredArgsConstructor
public enum AnalysisJobFailure {
    AI_WORKER_UNAVAILABLE("분석 서버에 연결하지 못했습니다."),
    TIMED_OUT("분석이 제한 시간 안에 끝나지 않았습니다."),
    QUEUE_FULL("요청이 많아 분석을 시작하지 못했습니다. 잠시 후 다시 시도해주세요."),
    PREPARATION_FAILED("분석을 준비하는 중 오류가 발생했습니다.");

    private final String message;
}
