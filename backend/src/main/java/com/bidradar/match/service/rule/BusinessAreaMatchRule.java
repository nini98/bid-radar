package com.bidradar.match.service.rule;

import com.bidradar.bid.domain.BidNotice;
import com.bidradar.company.domain.Company;
import com.bidradar.match.service.CompanyProfileContext;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class BusinessAreaMatchRule implements ScoreRule {

    private static final String RULE_NAME = "businessAreaMatch";
    private static final int MAX_SCORE = 20;

    @Override
    public ScoreResult calculate(BidNotice bid, Company company, CompanyProfileContext profile) {
        if (profile.businessAreaNames() == null || profile.businessAreaNames().isEmpty()) {
            return ScoreResult.excluded(RULE_NAME, "보유 사업 분야 미설정");
        }
        String searchText = buildSearchText(bid);
        List<String> matched = profile.businessAreaNames().stream()
                .filter(keyword -> KeywordMatcher.contains(searchText, keyword))
                .sorted()
                .toList();

        if (matched.isEmpty()) {
            return new ScoreResult(RULE_NAME, 0, MAX_SCORE, "보유 사업 분야와 일치하는 내용 없음", matched);
        }
        return new ScoreResult(RULE_NAME, MAX_SCORE, MAX_SCORE,
                "보유 사업 분야 일치: " + String.join(", ", matched), matched);
    }

    private String buildSearchText(BidNotice bid) {
        String title = bid.getTitle() == null ? "" : bid.getTitle();
        String qualification = bid.getQualificationSummary() == null ? "" : bid.getQualificationSummary();
        return title + " " + qualification;
    }
}
