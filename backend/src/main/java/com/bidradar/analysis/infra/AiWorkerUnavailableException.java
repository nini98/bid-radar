package com.bidradar.analysis.infra;

/** AI Worker에 분석을 맡기지 못했다 (연결 실패, 시간 초과, 5xx 등). */
public class AiWorkerUnavailableException extends RuntimeException {

    public AiWorkerUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
