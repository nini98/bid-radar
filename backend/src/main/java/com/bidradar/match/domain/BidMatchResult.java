package com.bidradar.match.domain;

import com.bidradar.bid.domain.BidNotice;
import com.bidradar.company.domain.Company;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Entity
@Table(
        name = "bid_match_results",
        uniqueConstraints = @UniqueConstraint(name = "uk_bid_match_results_notice_company",
                columnNames = {"bid_notice_id", "company_id"})
)
@EntityListeners(AuditingEntityListener.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BidMatchResult {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "bid_notice_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_bid_match_results_bid_notice"))
    private BidNotice bidNotice;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_bid_match_results_company"))
    private Company company;

    // status=FAILED일 때, 그리고 채점할 조건이 없어 "점수 없음"일 때(Issue #92) null — DB 제약(V15의 ck_bid_match_results_status_consistency)과
    // 반드시 일치해야 한다. nullable=false로 두면 hibernate.check_nullability 활성 환경에서
    // FAILED 저장 시 flush 단계에서 PropertyValueException이 발생한다 (Codex 리뷰).
    @Column(name = "total_score", precision = 5, scale = 2)
    private BigDecimal totalScore;

    @Enumerated(EnumType.STRING)
    // total_score와 함께 null (FAILED, 점수 없음) — 위 total_score와 동일한 이유.
    @Column(name = "grade", length = 20)
    private MatchGrade grade;

    @Column(name = "score_tech", precision = 5, scale = 2)
    private BigDecimal scoreTech;

    @Column(name = "score_region", precision = 5, scale = 2)
    private BigDecimal scoreRegion;

    @Column(name = "score_budget", precision = 5, scale = 2)
    private BigDecimal scoreBudget;

    @Column(name = "score_business", precision = 5, scale = 2)
    private BigDecimal scoreBusiness;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "matched_keywords", columnDefinition = "jsonb")
    private String matchedKeywords;

    @Column(name = "score_reason", columnDefinition = "TEXT")
    private String scoreReason;

    /** 참가 자격 최종 판정 (Issue #92 원칙 2). FAILED이거나 채점 규칙 버전 2 이하면 null */
    @Enumerated(EnumType.STRING)
    @Column(name = "eligibility", length = 20)
    private EligibilityStatus eligibility;

    /** 지역·면허별 판정과 이유 목록. eligibility와 함께 있거나 함께 null이다 */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "eligibility_checks", columnDefinition = "jsonb")
    private String eligibilityChecks;

    @Column(name = "calculated_at", nullable = false)
    private LocalDateTime calculatedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private BidMatchResultStatus status;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    /** 이 결과를 계산한 채점 규칙 버전 (Issue #92). 성공·실패 모두 계산 시점의 현재 버전을 남긴다 */
    @Column(name = "rule_version", nullable = false)
    private int ruleVersion;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public static BidMatchResult create(BidNotice bidNotice,
                                         Company company,
                                         BigDecimal totalScore,
                                         MatchGrade grade,
                                         BigDecimal scoreTech,
                                         BigDecimal scoreRegion,
                                         BigDecimal scoreBudget,
                                         BigDecimal scoreBusiness,
                                         String matchedKeywords,
                                         String scoreReason,
                                         EligibilityStatus eligibility,
                                         String eligibilityChecks,
                                         LocalDateTime calculatedAt) {
        BidMatchResult result = new BidMatchResult();
        result.bidNotice = bidNotice;
        result.company = company;
        result.totalScore = totalScore;
        result.grade = grade;
        result.scoreTech = scoreTech;
        result.scoreRegion = scoreRegion;
        result.scoreBudget = scoreBudget;
        result.scoreBusiness = scoreBusiness;
        result.matchedKeywords = matchedKeywords;
        result.scoreReason = scoreReason;
        result.eligibility = eligibility;
        result.eligibilityChecks = eligibilityChecks;
        result.calculatedAt = calculatedAt;
        result.status = BidMatchResultStatus.SUCCESS;
        result.errorMessage = null;
        result.ruleVersion = MatchRuleVersion.CURRENT;
        return result;
    }

    /**
     * 계산이 처음부터 실패해 기존 row가 없는 경우 FAILED row를 생성한다.
     */
    public static BidMatchResult createFailed(BidNotice bidNotice, Company company, String errorMessage,
                                              LocalDateTime calculatedAt) {
        BidMatchResult result = new BidMatchResult();
        result.bidNotice = bidNotice;
        result.company = company;
        result.calculatedAt = calculatedAt;
        result.status = BidMatchResultStatus.FAILED;
        result.errorMessage = errorMessage;
        result.ruleVersion = MatchRuleVersion.CURRENT;
        return result;
    }

    public void update(BigDecimal totalScore,
                        MatchGrade grade,
                        BigDecimal scoreTech,
                        BigDecimal scoreRegion,
                        BigDecimal scoreBudget,
                        BigDecimal scoreBusiness,
                        String matchedKeywords,
                        String scoreReason,
                        EligibilityStatus eligibility,
                        String eligibilityChecks,
                        LocalDateTime calculatedAt) {
        this.totalScore = totalScore;
        this.grade = grade;
        this.scoreTech = scoreTech;
        this.scoreRegion = scoreRegion;
        this.scoreBudget = scoreBudget;
        this.scoreBusiness = scoreBusiness;
        this.matchedKeywords = matchedKeywords;
        this.scoreReason = scoreReason;
        this.eligibility = eligibility;
        this.eligibilityChecks = eligibilityChecks;
        this.calculatedAt = calculatedAt;
        this.status = BidMatchResultStatus.SUCCESS;
        this.errorMessage = null;
        this.ruleVersion = MatchRuleVersion.CURRENT;
    }

    /** 이 시각 이후에 시작한 계산이 성공해 저장한 결과인지. 그보다 먼저 시작해 실패한 계산이 덮지 않는다 (Issue #53) */
    public boolean isSuccessCalculatedSince(LocalDateTime attemptStartedAt) {
        return status == BidMatchResultStatus.SUCCESS && !calculatedAt.isBefore(attemptStartedAt);
    }

    /**
     * 재계산 실패 시 이전 성공 점수가 있어도 유지하지 않고 전부 비운다 — 재계산 트리거 자체가
     * 프로필/공고 데이터 변경을 의미하므로 이전 점수는 stale하다고 판단했기 때문이다 (Issue #40).
     */
    public void markFailed(String errorMessage, LocalDateTime calculatedAt) {
        this.totalScore = null;
        this.grade = null;
        this.scoreTech = null;
        this.scoreRegion = null;
        this.scoreBudget = null;
        this.scoreBusiness = null;
        this.matchedKeywords = null;
        this.scoreReason = null;
        this.eligibility = null;
        this.eligibilityChecks = null;
        this.calculatedAt = calculatedAt;
        this.status = BidMatchResultStatus.FAILED;
        this.errorMessage = errorMessage;
        this.ruleVersion = MatchRuleVersion.CURRENT;
    }
}
