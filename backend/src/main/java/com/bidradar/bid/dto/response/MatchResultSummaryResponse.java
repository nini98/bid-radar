package com.bidradar.bid.dto.response;

import com.bidradar.match.domain.BidMatchResultStatus;
import com.bidradar.match.domain.EligibilityStatus;
import com.bidradar.match.domain.MatchGrade;

import java.math.BigDecimal;

public record MatchResultSummaryResponse(
        BidMatchResultStatus status,
        BigDecimal totalScore,
        MatchGrade grade,
        String displayText,
        EligibilityStatus eligibility
) {
    public MatchResultSummaryResponse(BidMatchResultStatus status, BigDecimal totalScore, MatchGrade grade,
                                      EligibilityStatus eligibility) {
        this(status, totalScore, grade, grade != null ? grade.getDisplayText() : null, eligibility);
    }
}
