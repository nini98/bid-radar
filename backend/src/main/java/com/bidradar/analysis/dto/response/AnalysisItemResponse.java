package com.bidradar.analysis.dto.response;

import java.util.List;

/** @param sourceAttachmentIds 이 항목이 나온 첨부파일 (우선순위 순) */
public record AnalysisItemResponse(String text, List<Long> sourceAttachmentIds) {}
