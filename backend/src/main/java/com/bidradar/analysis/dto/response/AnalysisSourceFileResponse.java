package com.bidradar.analysis.dto.response;

/**
 * 결과를 만든 작업의 대상 파일. 항목의 출처 번호를 이름표로 바꾸는 데 쓴다.
 *
 * @param superseded  분석한 뒤 변경공고로 바뀌어 이전 차수가 된 첨부인지. 하나라도 true면 화면이 "바뀌기 전 첨부로 만든 결과"라고 안내한다
 * @param read        이 파일을 읽어 결과에 반영했는지
 * @param isTruncated 문서가 길어 앞부분만 읽었는지
 */
public record AnalysisSourceFileResponse(
        Long attachmentId,
        String fileName,
        boolean superseded,
        boolean read,
        boolean isTruncated
) {}
