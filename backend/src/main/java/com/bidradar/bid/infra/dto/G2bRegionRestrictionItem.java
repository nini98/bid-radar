package com.bidradar.bid.infra.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** 나라장터 참가가능지역 조회(getBidPblancListInfoPrtcptPsblRgn) 응답 한 행. 공고·차수마다 지역 수만큼 온다 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record G2bRegionRestrictionItem(
        String bidNtceNo,
        String bidNtceOrd,
        String lmtSno,
        String prtcptPsblRgnNm
) {}
