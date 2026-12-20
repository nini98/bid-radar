package com.bidradar.analysis.dto.response;

/** 결과를 만든 작업이 읽은 파일. 항목의 출처 번호를 파일 이름으로 바꾸는 데 쓴다 */
public record AnalysisSourceFileResponse(Long attachmentId, String fileName) {}
