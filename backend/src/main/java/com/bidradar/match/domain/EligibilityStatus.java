package com.bidradar.match.domain;

import java.util.Collection;
import java.util.Comparator;

/** 참가 자격 판정. 뒤로 갈수록 나쁜 판정이고, 이 순서로 최종 판정을 고른다 (Issue #92 원칙 2) */
public enum EligibilityStatus {
    /** 참가할 수 있다고 확실함 */
    ELIGIBLE,
    /** 회사나 공고 정보가 부족해 확실하지 않음 */
    NEEDS_CHECK,
    /** 참가할 수 없다고 확실함 */
    INELIGIBLE;

    /** 조건별 판정 중 가장 나쁜 것이 최종 판정이다. 모두 가능해야 참가 가능이다 */
    public static EligibilityStatus worstOf(Collection<EligibilityStatus> statuses) {
        return statuses.stream().max(Comparator.naturalOrder()).orElse(ELIGIBLE);
    }
}
