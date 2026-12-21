package com.bidradar.bid.service;

import com.bidradar.bid.domain.BidAttachment;
import com.bidradar.bid.domain.BidNotice;
import com.bidradar.bid.dto.response.BidAttachmentResponse;
import com.bidradar.bid.dto.response.BidNoticeDetailResponse;
import com.bidradar.bid.dto.response.EligibilityCheckResponse;
import com.bidradar.bid.dto.response.LicenseGroupResponse;
import com.bidradar.bid.dto.response.MatchResultResponse;
import com.bidradar.bid.dto.response.RuleScoreResponse;
import com.bidradar.match.domain.BidMatchResult;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

import java.util.List;

@Mapper(componentModel = "spring", imports = LicenseGroupResponse.class)
public interface BidNoticeMapper {

    @Mapping(source = "downloaded", target = "isDownloaded")
    @Mapping(source = "analyzed", target = "isAnalyzed")
    BidAttachmentResponse toAttachmentResponse(BidAttachment attachment);

    @Mapping(source = "grade.displayText", target = "displayText")
    @Mapping(source = "matchedKeywords", target = "ruleScores", qualifiedByName = "toRuleScores")
    @Mapping(source = "eligibilityChecks", target = "eligibilityChecks", qualifiedByName = "toEligibilityChecks")
    MatchResultResponse toMatchResultResponse(BidMatchResult matchResult);

    /** 저장된 규칙별 결과 JSON을 계산 순서대로 항목 목록으로 바꾼다. 읽을 수 없으면 빈 목록 */
    @Named("toRuleScores")
    default List<RuleScoreResponse> toRuleScores(String matchedKeywords) {
        return MatchDetailJsonReader.readRuleScores(matchedKeywords);
    }

    /** 저장된 지역·면허별 참가 자격 판정 JSON을 목록으로 바꾼다. 읽을 수 없으면 빈 목록 */
    @Named("toEligibilityChecks")
    default List<EligibilityCheckResponse> toEligibilityChecks(String eligibilityChecks) {
        return MatchDetailJsonReader.readEligibilityChecks(eligibilityChecks);
    }

    @Mapping(source = "notice.id", target = "id")
    @Mapping(source = "notice.externalNoticeId", target = "externalNoticeId")
    @Mapping(source = "notice.title", target = "title")
    @Mapping(source = "notice.agency", target = "agency")
    @Mapping(source = "notice.budget", target = "budget")
    @Mapping(source = "notice.region", target = "region")
    @Mapping(source = "notice.bidType", target = "bidType")
    @Mapping(source = "notice.contractType", target = "contractType")
    @Mapping(source = "notice.industryRestriction", target = "industryRestriction")
    @Mapping(source = "notice.regionRestriction", target = "regionRestriction")
    @Mapping(target = "licenseRestrictions", expression = "java(LicenseGroupResponse.from(notice.getLicenseRestrictions()))")
    @Mapping(source = "notice.qualificationSummary", target = "qualificationSummary")
    @Mapping(source = "notice.noticeUrl", target = "noticeUrl")
    @Mapping(source = "notice.publishedAt", target = "publishedAt")
    @Mapping(source = "notice.questionDeadline", target = "questionDeadline")
    @Mapping(source = "notice.documentDeadline", target = "documentDeadline")
    @Mapping(source = "notice.bidDeadline", target = "bidDeadline")
    @Mapping(source = "notice.openAt", target = "openAt")
    @Mapping(source = "notice.status", target = "status")
    @Mapping(source = "notice.collectedAt", target = "collectedAt")
    @Mapping(source = "attachmentResponses", target = "attachments")
    @Mapping(source = "matchResult", target = "matchResult")
    BidNoticeDetailResponse toDetailResponse(BidNotice notice, List<BidAttachmentResponse> attachmentResponses, BidMatchResult matchResult);
}
