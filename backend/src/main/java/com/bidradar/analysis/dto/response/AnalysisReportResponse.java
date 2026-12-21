package com.bidradar.analysis.dto.response;

import java.util.List;

/**
 * 공고 하나를 입찰 검토 순서로 정리한 결과. AI Worker가 bid_analyses.report에 저장한 JSON과 모양이 같다.
 * 문서에서 찾지 못한 값은 null이거나 빈 목록이다.
 *
 * @param disqualifiers    놓치면 탈락하는 조건
 * @param schedule         날짜순 일정
 * @param documentGroups   단계별 준비 서류
 * @param documentsNote    서류 전체에 걸리는 조건 (발급일, 파일 크기 등)
 * @param burdens          부담이 되는 조건. 중요한 순서로 최대 5개
 * @param questions        발주처에 물어볼 것 (문서끼리 다른 내용, 오기로 보이는 값, 없는 문서)
 * @param constructionDetails 시공 세부 기준. 공사가 아니면 비어 있다
 */
public record AnalysisReportResponse(
        Overview overview,
        List<Item> disqualifiers,
        Evaluation evaluation,
        List<ScheduleItem> schedule,
        List<DocumentGroup> documentGroups,
        String documentsNote,
        List<Item> burdens,
        List<Item> questions,
        List<Item> constructionDetails
) {

    /** @param amount 문서에 적힌 금액. null이면 화면이 나라장터 금액을 대신 보여준다 */
    public record Overview(
            String title,
            String work,
            String amount,
            String period,
            String awardMethod,
            String participation
    ) {}

    /** @param sourceAttachmentIds 이 항목이 나온 첨부파일. 비어 있지 않다 */
    public record Item(String title, String detail, List<Long> sourceAttachmentIds) {}

    /** @param technicalWeight 공고문이 정한 기술 평가 비중. AI가 매긴 점수가 아니다 */
    public record Evaluation(Integer technicalWeight, Integer priceWeight, List<Item> items) {}

    public record ScheduleItem(String when, String title, String detail, List<Long> sourceAttachmentIds) {}

    public record DocumentGroup(String stage, List<String> documents, List<Long> sourceAttachmentIds) {}
}
