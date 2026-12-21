package com.bidradar.match.service.eligibility;

import com.bidradar.bid.domain.BidNotice;
import com.bidradar.company.domain.Company;
import com.bidradar.match.service.CompanyProfileContext;

/** 참가 자격 조건 하나를 판정한다. 점수에는 영향을 주지 않는다 (Issue #92 원칙 2) */
public interface EligibilityRule {

    EligibilityCheck evaluate(BidNotice bid, Company company, CompanyProfileContext profile);
}
