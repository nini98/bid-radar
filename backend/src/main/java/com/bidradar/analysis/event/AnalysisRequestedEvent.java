package com.bidradar.analysis.event;

/** 분석 작업과 대상 파일이 커밋된 뒤 준비(다운로드, AI Worker 호출)를 시작하라는 신호. */
public record AnalysisRequestedEvent(Long analysisJobId, Long bidNoticeId) {}
