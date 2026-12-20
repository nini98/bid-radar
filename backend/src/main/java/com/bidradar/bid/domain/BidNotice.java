package com.bidradar.bid.domain;

import com.bidradar.common.domain.BaseEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

@Getter
@Entity
@Table(name = "bid_notices")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BidNotice extends BaseEntity {

    @Column(name = "external_notice_id", nullable = false, length = 100, unique = true)
    private String externalNoticeId;

    @Column(name = "source", nullable = false, length = 50)
    private String source;

    @Column(name = "title", nullable = false, length = 500)
    private String title;

    @Column(name = "agency", length = 200)
    private String agency;

    @Column(name = "budget")
    private Long budget;

    @Column(name = "region", length = 100)
    private String region;

    @Column(name = "bid_type", length = 50)
    private String bidType;

    @Column(name = "contract_type", length = 50)
    private String contractType;

    @Column(name = "industry_restriction", length = 100)
    private String industryRestriction;

    /** 참가 가능 지역을 ", "로 이어 붙인 값. null은 아직 받지 못함, 빈 문자열은 제한 없음 */
    @Column(name = "region_restriction", columnDefinition = "TEXT")
    private String regionRestriction;

    /** 면허제한. null은 아직 받지 못함, 그룹이 비어 있으면 제한 없음 */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "license_restrictions", columnDefinition = "jsonb")
    private LicenseRestrictions licenseRestrictions;

    @Column(name = "qualification_summary", columnDefinition = "TEXT")
    private String qualificationSummary;

    @Column(name = "notice_url", columnDefinition = "TEXT")
    private String noticeUrl;

    @Column(name = "published_at")
    private LocalDateTime publishedAt;

    @Column(name = "question_deadline")
    private LocalDateTime questionDeadline;

    @Column(name = "document_deadline")
    private LocalDateTime documentDeadline;

    @Column(name = "bid_deadline")
    private LocalDateTime bidDeadline;

    @Column(name = "open_at")
    private LocalDateTime openAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private BidStatus status;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "raw_data", columnDefinition = "jsonb")
    private String rawData;

    @Column(name = "collected_at")
    private LocalDateTime collectedAt;

    /** 저장된 내용의 공고 차수 (bidNtceOrd). 더 큰 차수를 받을 때만 공고 내용을 바꾼다 */
    @Column(name = "notice_order", nullable = false)
    private int noticeOrder;

    public static BidNotice create(String externalNoticeId, String source, String title, BidStatus status) {
        BidNotice notice = new BidNotice();
        notice.externalNoticeId = externalNoticeId;
        notice.source = source;
        notice.title = title;
        notice.status = status;
        notice.collectedAt = LocalDateTime.now();
        return notice;
    }

    public static BidNotice create(com.bidradar.bid.service.command.BidNoticeCreateCommand cmd) {
        BidNotice notice = new BidNotice();
        notice.externalNoticeId = cmd.externalNoticeId();
        notice.source = cmd.source();
        notice.title = cmd.title();
        notice.status = cmd.canceled() ? BidStatus.CANCELED : BidStatus.OPEN;
        notice.noticeOrder = cmd.noticeOrder();
        notice.agency = cmd.agency();
        notice.budget = cmd.budget();
        notice.region = cmd.region();
        notice.bidType = cmd.bidType();
        notice.contractType = cmd.contractType();
        notice.industryRestriction = cmd.industryRestriction();
        notice.qualificationSummary = cmd.qualificationSummary();
        notice.noticeUrl = cmd.noticeUrl();
        notice.publishedAt = cmd.publishedAt();
        notice.documentDeadline = cmd.documentDeadline();
        notice.bidDeadline = cmd.bidDeadline();
        notice.openAt = cmd.openAt();
        notice.rawData = cmd.rawData();
        notice.collectedAt = LocalDateTime.now();
        return notice;
    }

    /**
     * 더 큰 차수(변경공고·취소공고)의 내용으로 바꾼다. 공고일은 처음 공고일을 유지해, 정정만 한 공고가
     * 최신 공고처럼 보이지 않게 한다. 분류명은 새 값이 비어 있으면 기존 값을 둔다. 참가 제한은 따로 갱신한다.
     * 상태는 최신 차수를 따른다 (취소공고면 취소, 아니면 진행 중).
     *
     * @throws IllegalArgumentException 저장된 차수보다 크지 않은 차수
     */
    public void revise(com.bidradar.bid.service.command.BidNoticeCreateCommand cmd) {
        if (cmd.noticeOrder() <= this.noticeOrder) {
            throw new IllegalArgumentException("저장된 차수보다 큰 차수만 반영한다: stored=" + this.noticeOrder
                    + ", received=" + cmd.noticeOrder());
        }
        this.noticeOrder = cmd.noticeOrder();
        this.title = cmd.title();
        this.agency = cmd.agency();
        this.budget = cmd.budget();
        this.region = cmd.region();
        this.bidType = cmd.bidType();
        this.contractType = cmd.contractType();
        this.industryRestriction = cmd.industryRestriction();
        if (cmd.qualificationSummary() != null && !cmd.qualificationSummary().isBlank()) {
            this.qualificationSummary = cmd.qualificationSummary();
        }
        this.noticeUrl = cmd.noticeUrl();
        this.documentDeadline = cmd.documentDeadline();
        this.bidDeadline = cmd.bidDeadline();
        this.openAt = cmd.openAt();
        this.rawData = cmd.rawData();
        if (cmd.canceled()) {
            this.status = BidStatus.CANCELED;
        } else if (this.status == BidStatus.CANCELED) {
            this.status = BidStatus.OPEN;
        }
    }

    public boolean isCanceled() {
        return this.status == BidStatus.CANCELED;
    }

    /**
     * 참가 가능 지역을 채우거나 갱신한다. 새 공고를 저장할 때와 수집을 다시 돌렸을 때 쓴다.
     * 정보를 받지 못했으면(null) 기존 값을 지우지 않는다.
     *
     * @return 값이 바뀌었는지. 바뀌었으면 적합도를 다시 계산해야 한다
     */
    public boolean updateRegionRestriction(String regionRestriction) {
        if (regionRestriction == null || regionRestriction.equals(this.regionRestriction)) return false;
        this.regionRestriction = regionRestriction;
        return true;
    }

    /** 받은 면허제한이 저장된 값과 다를 때만 바꾼다. null(받지 못함)은 기존 값을 지우지 않는다 */
    public boolean updateLicenseRestrictions(LicenseRestrictions licenseRestrictions) {
        if (licenseRestrictions == null || licenseRestrictions.equals(this.licenseRestrictions)) return false;
        this.licenseRestrictions = licenseRestrictions;
        return true;
    }

    /**
     * 분류명이 비어 있을 때만 채운다 (분류명 수집 전에 저장된 공고). 이미 있는 값은 바꾸지 않는다.
     * 차수가 바뀌어 값이 바뀌는 경우는 {@link #revise}가 반영한다.
     */
    public boolean fillQualificationSummary(String qualificationSummary) {
        if (this.qualificationSummary != null || qualificationSummary == null || qualificationSummary.isBlank()) {
            return false;
        }
        this.qualificationSummary = qualificationSummary;
        return true;
    }

    public void close() {
        if (this.status == BidStatus.CLOSED) {
            throw new IllegalStateException("이미 마감된 공고입니다.");
        }
        this.status = BidStatus.CLOSED;
    }

    public void cancel() {
        if (this.status == BidStatus.CANCELED) {
            throw new IllegalStateException("이미 취소된 공고입니다.");
        }
        this.status = BidStatus.CANCELED;
    }
}
