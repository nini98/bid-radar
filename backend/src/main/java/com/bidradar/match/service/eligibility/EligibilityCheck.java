package com.bidradar.match.service.eligibility;

import com.bidradar.match.domain.EligibilityStatus;
import com.bidradar.match.domain.EligibilityType;

/**
 * 참가 자격 조건 하나의 판정과 이유.
 *
 * @param profileRequired 회사 프로필에 값을 적지 않아 판정하지 못했는지. 화면이 프로필 설정 링크를 붙인다
 */
public record EligibilityCheck(
        EligibilityType type,
        EligibilityStatus status,
        String reason,
        boolean profileRequired
) {

    static EligibilityCheck eligible(EligibilityType type, String reason) {
        return new EligibilityCheck(type, EligibilityStatus.ELIGIBLE, reason, false);
    }

    static EligibilityCheck needsCheck(EligibilityType type, String reason) {
        return new EligibilityCheck(type, EligibilityStatus.NEEDS_CHECK, reason, false);
    }

    static EligibilityCheck profileRequired(EligibilityType type, String reason) {
        return new EligibilityCheck(type, EligibilityStatus.NEEDS_CHECK, reason, true);
    }

    static EligibilityCheck ineligible(EligibilityType type, String reason) {
        return new EligibilityCheck(type, EligibilityStatus.INELIGIBLE, reason, false);
    }
}
