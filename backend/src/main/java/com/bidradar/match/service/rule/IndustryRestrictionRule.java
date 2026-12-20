package com.bidradar.match.service.rule;

import com.bidradar.bid.domain.BidNotice;
import com.bidradar.bid.domain.LicenseRestrictions;
import com.bidradar.company.domain.Company;
import com.bidradar.match.service.CompanyProfileContext;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 업종(면허) 제한. 참가할 수 있다고 확실할 때만 만점을 준다.
 * 회사 보유 면허 입력은 EPIC-02-company-license에서 추가하므로, 지금은 제한이 있으면 판정할 수 없어 0점이다.
 */
@Component
public class IndustryRestrictionRule implements ScoreRule {

    private static final String RULE_NAME = "industryRestriction";
    private static final int MAX_SCORE = 10;

    @Override
    public ScoreResult calculate(BidNotice bid, Company company, CompanyProfileContext profile) {
        LicenseRestrictions restrictions = bid.getLicenseRestrictions();

        if (restrictions == null) {
            return new ScoreResult(RULE_NAME, 0, 0, "업종 제한 정보 없음 (미수집, 채점 제외)", List.of());
        }
        if (restrictions.isEmpty()) {
            // 목록 API는 제한 있음(Y)인데 면허제한 조회에 행이 없으면 어떤 면허인지 몰라 판정할 수 없다
            if (isFlaggedRestricted(bid)) {
                return new ScoreResult(RULE_NAME, 0, MAX_SCORE, "업종 제한 있음 (면허 정보 없음) - 확인 필요", List.of());
            }
            return new ScoreResult(RULE_NAME, MAX_SCORE, MAX_SCORE, "업종 제한 없음", List.of());
        }
        return new ScoreResult(RULE_NAME, 0, MAX_SCORE,
                "제한 면허: " + restrictions.summarize() + " / 회사 보유 면허를 설정하면 판정할 수 있습니다", List.of());
    }

    private static boolean isFlaggedRestricted(BidNotice bid) {
        String flag = bid.getIndustryRestriction();
        return flag != null && "Y".equalsIgnoreCase(flag.trim());
    }
}
