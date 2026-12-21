package com.bidradar.bid.dto.query;

/** 목록의 참가 자격 필터. 보내지 않으면 전체다 */
public enum EligibilityFilter {
    /** 참가 가능만 */
    ELIGIBLE_ONLY,
    /** 참가 불가 제외. 판정이 없는 공고(계산 전·실패)는 남는다 */
    EXCLUDE_INELIGIBLE
}
