package com.bidradar.match.domain;

/**
 * 적합도 채점 규칙의 버전. 채점 방식이 바뀌면 올린다.
 * 서버가 시작할 때 이보다 낮은 버전으로 계산된 결과가 있는 회사를 다시 계산한다 (Issue #92).
 *
 * <ul>
 *   <li>1: 미설정·공고 정보 없음을 항목마다 다르게 처리(만점 또는 0점)</li>
 *   <li>2: 회사가 적은 조건만 채점, 채점할 조건이 없으면 점수 없음</li>
 *   <li>3: 참가 자격(지역·면허 제한)을 점수에서 빼고 따로 판정</li>
 * </ul>
 */
public final class MatchRuleVersion {

    public static final int CURRENT = 3;

    private MatchRuleVersion() {
    }
}
