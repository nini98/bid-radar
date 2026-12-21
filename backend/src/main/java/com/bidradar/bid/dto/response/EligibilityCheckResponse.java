package com.bidradar.bid.dto.response;

import com.bidradar.match.domain.EligibilityStatus;
import com.bidradar.match.domain.EligibilityType;

/**
 * 참가 자격 조건 하나의 판정.
 *
 * @param profileRequired 회사 프로필에 값을 적지 않아 판정하지 못했는지
 */
public record EligibilityCheckResponse(EligibilityType type, EligibilityStatus status, String reason,
                                       boolean profileRequired) {
}
