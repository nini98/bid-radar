package com.bidradar.bid.repository;

import com.bidradar.bid.domain.BidStatus;
import com.bidradar.bid.domain.QBidNotice;
import com.bidradar.bid.dto.query.BidSortType;
import com.bidradar.bid.dto.response.BidNoticeSummaryResponse;
import com.bidradar.bid.dto.response.MatchResultSummaryResponse;
import com.bidradar.common.region.RegionNames;
import com.bidradar.match.domain.EligibilityStatus;
import com.bidradar.match.domain.QBidMatchResult;
import com.querydsl.core.BooleanBuilder;
import com.querydsl.core.types.OrderSpecifier;
import com.querydsl.core.types.Projections;
import com.querydsl.core.types.dsl.CaseBuilder;
import com.querydsl.jpa.impl.JPAQueryFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@RequiredArgsConstructor
public class BidNoticeRepositoryImpl implements BidNoticeRepositoryCustom {

    private final JPAQueryFactory queryFactory;
    private final Clock clock;
    private static final QBidNotice bid = QBidNotice.bidNotice;
    private static final QBidMatchResult matchResult = QBidMatchResult.bidMatchResult;
    private static final char LIKE_ESCAPE = '\\';

    @Override
    public Page<BidNoticeSummaryResponse> search(BidSearchCondition condition, Pageable pageable) {
        BooleanBuilder where = buildWhere(condition);
        BooleanBuilder matchJoinCondition = buildMatchJoinCondition(condition);

        List<BidNoticeSummaryResponse> content = queryFactory
                .select(Projections.constructor(BidNoticeSummaryResponse.class,
                        bid.id,
                        bid.title,
                        bid.agency,
                        bid.budget,
                        bid.region,
                        bid.bidType,
                        bid.status,
                        bid.bidDeadline,
                        bid.publishedAt,
                        Projections.constructor(MatchResultSummaryResponse.class,
                                matchResult.status,
                                matchResult.totalScore,
                                matchResult.grade,
                                matchResult.eligibility
                        )
                ))
                .from(bid)
                .leftJoin(matchResult).on(matchJoinCondition)
                .where(where)
                .orderBy(orderBy(condition.sort()))
                .offset(pageable.getOffset())
                .limit(pageable.getPageSize())
                .fetch();

        long total = queryFactory
                .select(bid.count())
                .from(bid)
                .leftJoin(matchResult).on(matchJoinCondition)
                .where(where)
                .fetchOne();

        return new PageImpl<>(content, pageable, total);
    }

    @Override
    public long countTodayNew() {
        LocalDateTime todayStart = LocalDate.now(clock).atStartOfDay();
        Long count = queryFactory
                .select(bid.count())
                .from(bid)
                .where(bid.publishedAt.goe(todayStart))
                .fetchOne();
        return count != null ? count : 0L;
    }

    @Override
    public long countTodayDeadline() {
        LocalDateTime todayStart = LocalDate.now(clock).atStartOfDay();
        LocalDateTime todayEnd = todayStart.plusDays(1);
        Long count = queryFactory
                .select(bid.count())
                .from(bid)
                .where(
                        bid.bidDeadline.goe(todayStart),
                        bid.bidDeadline.lt(todayEnd),
                        bid.status.eq(BidStatus.OPEN)
                )
                .fetchOne();
        return count != null ? count : 0L;
    }

    /** 시·도만 적힌 공고("경기도")와 시·군·구까지 적힌 공고("경기도 수원시"), 옛 이름 공고를 함께 찾는다 */
    private static BooleanBuilder regionIn(String sido) {
        BooleanBuilder region = new BooleanBuilder();
        for (String name : RegionNames.sidoNames(sido)) {
            region.or(bid.region.eq(name)).or(bid.region.like(escapeLike(name) + " %", LIKE_ESCAPE));
        }
        return region;
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private BooleanBuilder buildWhere(BidSearchCondition condition) {
        BooleanBuilder builder = new BooleanBuilder();
        builder.and(bid.status.eq(BidStatus.OPEN));

        if (StringUtils.hasText(condition.keyword())) {
            builder.and(bid.title.containsIgnoreCase(condition.keyword())
                    .or(bid.agency.containsIgnoreCase(condition.keyword())));
        }
        if (StringUtils.hasText(condition.region())) {
            builder.and(regionIn(condition.region()));
        }
        if (condition.budgetMin() != null) {
            builder.and(bid.budget.goe(condition.budgetMin()));
        }
        if (condition.budgetMax() != null) {
            builder.and(bid.budget.loe(condition.budgetMax()));
        }
        if (condition.deadlineDays() != null) {
            LocalDateTime deadline = LocalDateTime.now(clock).plusDays(condition.deadlineDays());
            builder.and(bid.bidDeadline.loe(deadline));
        }
        if (condition.grade() != null) {
            builder.and(matchResult.grade.eq(condition.grade()));
        }
        if (condition.eligibility() != null) {
            builder.and(switch (condition.eligibility()) {
                case ELIGIBLE_ONLY -> matchResult.eligibility.eq(EligibilityStatus.ELIGIBLE);
                // 판정이 없는 공고(계산 전·실패)는 불가라고 확인된 것이 아니므로 남긴다
                case EXCLUDE_INELIGIBLE -> matchResult.eligibility.isNull()
                        .or(matchResult.eligibility.ne(EligibilityStatus.INELIGIBLE));
            });
        }
        return builder;
    }

    private BooleanBuilder buildMatchJoinCondition(BidSearchCondition condition) {
        BooleanBuilder builder = new BooleanBuilder(matchResult.bidNotice.id.eq(bid.id));
        if (condition.companyId() != null) {
            builder.and(matchResult.company.id.eq(condition.companyId()));
        } else {
            builder.and(matchResult.company.id.isNull());
        }
        return builder;
    }

    /** 참가 불가는 점수와 관계없이 맨 뒤로 보낸다 (Issue #92) */
    private static OrderSpecifier<Integer> ineligibleLast() {
        return new CaseBuilder()
                .when(matchResult.eligibility.eq(EligibilityStatus.INELIGIBLE)).then(1)
                .otherwise(0)
                .asc();
    }

    private OrderSpecifier<?>[] orderBy(BidSortType sort) {
        return switch (sort) {
            case DEADLINE -> new OrderSpecifier<?>[]{bid.bidDeadline.asc()};
            case SCORE -> new OrderSpecifier<?>[]{ineligibleLast(), matchResult.totalScore.desc().nullsLast(), bid.publishedAt.desc(), bid.id.desc()};
            case LATEST -> new OrderSpecifier<?>[]{bid.publishedAt.desc()};
        };
    }
}
