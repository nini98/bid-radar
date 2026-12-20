package com.bidradar.bid.infra.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 나라장터 면허제한 조회(getBidPblancListInfoLicenseLimit) 응답 행.
 * 같은 공고·차수 안에서 제한그룹(lmtGrpNo)끼리는 "또는", 같은 그룹 안은 "모두 필요"로 본다 (나라장터 관례).
 *
 * @param lcnsLmtNm            "면허명/코드" (예: "소프트웨어사업자(컴퓨터관련서비스사업)/1468")
 * @param permsnIndstrytyList  면허 대신 인정하는 업종 "[업종명/코드],[업종명/코드]"
 * @param indstrytyMfrcFldList 주력분야 "[그룹순번^주력분야^주력분야],[…]"
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record G2bLicenseLimitItem(
        String bidNtceNo,
        String bidNtceOrd,
        String lmtGrpNo,
        String lmtSno,
        String lcnsLmtNm,
        String permsnIndstrytyList,
        String indstrytyMfrcFldList
) {
}
