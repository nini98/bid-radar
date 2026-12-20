package com.bidradar.match.service;

import java.util.List;
import java.util.Set;

public record CompanyProfileContext(
        Set<String> techTagNames,
        Set<String> businessAreaNames,
        List<String> preferredRegions,
        Long budgetMin,
        Long budgetMax,
        Integer deadlineMinDays,
        List<String> preferredBidTypes,
        List<String> preferredContractTypes,
        /** 회사 보유 면허 코드. 비었으면 보유 면허 미설정 */
        Set<String> licenseCodes
) {}
