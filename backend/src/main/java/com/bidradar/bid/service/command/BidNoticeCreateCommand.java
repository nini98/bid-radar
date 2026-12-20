package com.bidradar.bid.service.command;

import java.time.LocalDateTime;

public record BidNoticeCreateCommand(
        String externalNoticeId,
        String source,
        String title,
        String agency,
        Long budget,
        String region,
        String bidType,
        String contractType,
        String industryRestriction,
        String noticeUrl,
        LocalDateTime publishedAt,
        LocalDateTime documentDeadline,
        LocalDateTime bidDeadline,
        LocalDateTime openAt,
        String rawData,
        String qualificationSummary,
        /** 공고 차수 (bidNtceOrd, "000" → 0) */
        int noticeOrder,
        /** 취소공고 행인지 */
        boolean canceled
) {}
