package com.bidradar.analysis.dto.response;

/**
 * @param analyzable        분석할 수 있는 첨부파일이 있는지. false면 화면은 버튼 대신 이유를 보여준다
 * @param latestJob         가장 최근 분석 요청. 한 번도 요청하지 않았으면 null
 * @param result            가장 최근의 성공 결과. latestJob이 실패해도 이전 결과가 남는다. 없으면 null
 * @param hasOutdatedResult 예전 방식(문서별 요약)으로 만든 결과만 있는지. true면 result는 null이고 화면은 다시 분석하도록 안내한다
 */
public record AnalysisDetailResponse(
        boolean analyzable,
        AnalysisJobResponse latestJob,
        BidAnalysisResponse result,
        boolean hasOutdatedResult
) {}
