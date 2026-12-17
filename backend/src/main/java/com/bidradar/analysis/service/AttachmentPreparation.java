package com.bidradar.analysis.service;

import java.util.List;

/**
 * 분석할 첨부파일을 준비한 결과. 둘 다 비어 있으면 분석할 수 있는 첨부파일이 없는 공고다.
 *
 * @param readyAttachmentIds  저장이 끝나 분석할 수 있는 파일 (우선순위 순)
 * @param failedAttachmentIds 분석 대상이지만 받지 못한 파일
 */
public record AttachmentPreparation(List<Long> readyAttachmentIds, List<Long> failedAttachmentIds) {

    public boolean hasNoTarget() {
        return readyAttachmentIds.isEmpty() && failedAttachmentIds.isEmpty();
    }
}
