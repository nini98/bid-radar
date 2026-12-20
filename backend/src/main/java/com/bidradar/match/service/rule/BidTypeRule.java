package com.bidradar.match.service.rule;

import com.bidradar.bid.domain.BidNotice;
import com.bidradar.company.domain.Company;
import com.bidradar.match.service.CompanyProfileContext;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
public class BidTypeRule implements ScoreRule {

    private static final String RULE_NAME = "bidType";
    private static final int PART_SCORE = 5;

    @Override
    public ScoreResult calculate(BidNotice bid, Company company, CompanyProfileContext profile) {
        List<String> matched = new ArrayList<>();
        List<String> reasons = new ArrayList<>();

        // 입찰 방식·계약 방식을 각각 5점으로 보고, 채점할 수 있는 쪽만 점수와 만점에 넣는다 (Issue #92)
        Part bidTypePart = evaluate(profile.preferredBidTypes(), bid.getBidType(), "입찰 방식", matched, reasons);
        Part contractTypePart = evaluate(profile.preferredContractTypes(), bid.getContractType(), "계약 방식", matched, reasons);

        int score = bidTypePart.score() + contractTypePart.score();
        int maxScore = bidTypePart.maxScore() + contractTypePart.maxScore();
        return new ScoreResult(RULE_NAME, score, maxScore, String.join(", ", reasons), matched);
    }

    private Part evaluate(List<String> preferred, String actual, String label, List<String> matched, List<String> reasons) {
        if (preferred == null || preferred.isEmpty()) {
            reasons.add(label + " 선호 미설정");
            return Part.EXCLUDED;
        }
        if (actual == null || actual.isBlank()) {
            reasons.add("공고 " + label + " 정보 없음");
            return Part.EXCLUDED;
        }
        if (preferred.contains(actual)) {
            matched.add(actual);
            reasons.add(label + " 선호 일치: " + actual);
            return new Part(PART_SCORE, PART_SCORE);
        }
        reasons.add(label + " 선호와 불일치");
        return new Part(0, PART_SCORE);
    }

    private record Part(int score, int maxScore) {
        static final Part EXCLUDED = new Part(0, 0);
    }
}
