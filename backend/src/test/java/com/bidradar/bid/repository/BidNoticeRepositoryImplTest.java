package com.bidradar.bid.repository;

import com.bidradar.bid.dto.query.EligibilityFilter;
import com.bidradar.match.domain.EligibilityStatus;
import com.bidradar.auth.domain.User;
import com.bidradar.bid.domain.BidNotice;
import com.bidradar.bid.dto.query.BidSortType;
import com.bidradar.bid.dto.response.BidNoticeSummaryResponse;
import com.bidradar.bid.service.command.BidNoticeCreateCommand;
import com.bidradar.common.config.ClockConfig;
import com.bidradar.company.domain.Company;
import com.bidradar.config.JpaConfig;
import com.bidradar.match.domain.BidMatchResult;
import com.bidradar.match.domain.BidMatchResultStatus;
import com.bidradar.match.domain.MatchGrade;
import com.bidradar.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({JpaConfig.class, ClockConfig.class})
class BidNoticeRepositoryImplTest extends IntegrationTestBase {

    @Autowired
    TestEntityManager entityManager;

    @Autowired
    BidNoticeRepository bidNoticeRepository;

    @Test
    @DisplayName("companyId가 일치하는 매치 결과가 있으면 목록에 matchResult가 채워진다")
    void companyId가_일치하면_matchResult가_채워진다() {
        // given
        BidNotice bid = entityManager.persistAndFlush(createBid("20250101"));
        Company company = createCompany("owner1@bidradar.com");
        entityManager.persistAndFlush(BidMatchResult.create(
                bid, company, new BigDecimal("85.00"), MatchGrade.STRONG_REVIEW,
                new BigDecimal("40.00"), new BigDecimal("20.00"), new BigDecimal("15.00"), new BigDecimal("10.00"),
                "[\"백엔드\"]", "기술 태그 일치", EligibilityStatus.ELIGIBLE, "[]", LocalDateTime.now()));
        entityManager.clear();

        BidSearchCondition condition = new BidSearchCondition(
                null, null, null, null, null, null, null, company.getId(), BidSortType.LATEST);

        // when
        Page<BidNoticeSummaryResponse> page = bidNoticeRepository.search(condition, PageRequest.of(0, 20));

        // then
        assertThat(page.getContent()).hasSize(1);
        assertThat(page.getContent().get(0).matchResult()).isNotNull();
        assertThat(page.getContent().get(0).matchResult().status()).isEqualTo(BidMatchResultStatus.SUCCESS);
        assertThat(page.getContent().get(0).matchResult().totalScore()).isEqualByComparingTo("85.00");
        assertThat(page.getContent().get(0).matchResult().grade()).isEqualTo(MatchGrade.STRONG_REVIEW);
        assertThat(page.getContent().get(0).matchResult().displayText()).isEqualTo("적극 검토");
    }

    @Test
    @DisplayName("companyId가 null이면 매치 결과가 존재해도 matchResult가 null이다")
    void companyId가_null이면_matchResult가_null이다() {
        // given
        BidNotice bid = entityManager.persistAndFlush(createBid("20250102"));
        Company company = createCompany("owner2@bidradar.com");
        entityManager.persistAndFlush(BidMatchResult.create(
                bid, company, new BigDecimal("85.00"), MatchGrade.STRONG_REVIEW,
                null, null, null, null, null, null, EligibilityStatus.ELIGIBLE, "[]", LocalDateTime.now()));
        entityManager.clear();

        BidSearchCondition condition = new BidSearchCondition(
                null, null, null, null, null, null, null, null, BidSortType.LATEST);

        // when
        Page<BidNoticeSummaryResponse> page = bidNoticeRepository.search(condition, PageRequest.of(0, 20));

        // then
        assertThat(page.getContent()).hasSize(1);
        assertThat(page.getContent().get(0).matchResult()).isNull();
    }

    @Test
    @DisplayName("매치 결과가 FAILED면 row가 존재해도 status=FAILED로 목록에 노출된다")
    void 매치결과가_FAILED면_matchResult에_FAILED가_노출된다() {
        // given: FAILED row는 total_score가 null이지만 status가 채워져 있어, LEFT JOIN 미스(둘 다
        // null)와 구분된다. BidNoticeSummaryResponse의 compact 생성자는 status 유무로 정규화한다
        // (Issue #40 프론트 노출 Task).
        BidNotice bid = entityManager.persistAndFlush(createBid("20250103"));
        Company company = createCompany("owner3@bidradar.com");
        entityManager.persistAndFlush(BidMatchResult.createFailed(bid, company, "RuntimeException: 계산 중 오류", LocalDateTime.now()));
        entityManager.clear();

        BidSearchCondition condition = new BidSearchCondition(
                null, null, null, null, null, null, null, company.getId(), BidSortType.LATEST);

        // when
        Page<BidNoticeSummaryResponse> page = bidNoticeRepository.search(condition, PageRequest.of(0, 20));

        // then
        assertThat(page.getContent()).hasSize(1);
        assertThat(page.getContent().get(0).matchResult()).isNotNull();
        assertThat(page.getContent().get(0).matchResult().status()).isEqualTo(BidMatchResultStatus.FAILED);
        assertThat(page.getContent().get(0).matchResult().totalScore()).isNull();
        assertThat(page.getContent().get(0).matchResult().grade()).isNull();
    }

    @Test
    @DisplayName("grade 필터 적용 시 해당 등급의 매치 결과를 가진 공고만 반환된다")
    void grade_필터가_동작한다() {
        // given
        BidNotice strongBid = entityManager.persistAndFlush(createBid("20250103"));
        BidNotice recommendedBid = entityManager.persistAndFlush(createBid("20250104"));
        Company company = createCompany("owner3@bidradar.com");
        entityManager.persistAndFlush(BidMatchResult.create(
                strongBid, company, new BigDecimal("90.00"), MatchGrade.STRONG_REVIEW,
                null, null, null, null, null, null, EligibilityStatus.ELIGIBLE, "[]", LocalDateTime.now()));
        entityManager.persistAndFlush(BidMatchResult.create(
                recommendedBid, company, new BigDecimal("65.00"), MatchGrade.RECOMMENDED,
                null, null, null, null, null, null, EligibilityStatus.ELIGIBLE, "[]", LocalDateTime.now()));
        entityManager.clear();

        BidSearchCondition condition = new BidSearchCondition(
                null, null, null, null, null, MatchGrade.STRONG_REVIEW, null, company.getId(), BidSortType.LATEST);

        // when
        Page<BidNoticeSummaryResponse> page = bidNoticeRepository.search(condition, PageRequest.of(0, 20));

        // then
        assertThat(page.getContent()).hasSize(1);
        assertThat(page.getContent().get(0).id()).isEqualTo(strongBid.getId());
    }

    @Test
    @DisplayName("sort=score 정렬이 total_score 내림차순으로 동작한다")
    void sort_score가_total_score_기준으로_동작한다() {
        // given
        BidNotice lowScoreBid = entityManager.persistAndFlush(createBid("20250105"));
        BidNotice highScoreBid = entityManager.persistAndFlush(createBid("20250106"));
        Company company = createCompany("owner4@bidradar.com");
        entityManager.persistAndFlush(BidMatchResult.create(
                lowScoreBid, company, new BigDecimal("50.00"), MatchGrade.NEED_REVIEW,
                null, null, null, null, null, null, EligibilityStatus.ELIGIBLE, "[]", LocalDateTime.now()));
        entityManager.persistAndFlush(BidMatchResult.create(
                highScoreBid, company, new BigDecimal("95.00"), MatchGrade.STRONG_REVIEW,
                null, null, null, null, null, null, EligibilityStatus.ELIGIBLE, "[]", LocalDateTime.now()));
        entityManager.clear();

        BidSearchCondition condition = new BidSearchCondition(
                null, null, null, null, null, null, null, company.getId(), BidSortType.SCORE);

        // when
        Page<BidNoticeSummaryResponse> page = bidNoticeRepository.search(condition, PageRequest.of(0, 20));

        // then
        assertThat(page.getContent()).extracting(BidNoticeSummaryResponse::id)
                .containsExactly(highScoreBid.getId(), lowScoreBid.getId());
    }

    @Test
    @DisplayName("sort=score 정렬 시 매치 결과가 없는 공고는 점수가 있는 공고보다 뒤로 밀린다")
    void sort_score가_매치결과_없는_공고를_뒤로_보낸다() {
        // given
        BidNotice unmatchedBid = entityManager.persistAndFlush(createBid("20250107"));
        BidNotice matchedBid = entityManager.persistAndFlush(createBid("20250108"));
        Company company = createCompany("owner5@bidradar.com");
        entityManager.persistAndFlush(BidMatchResult.create(
                matchedBid, company, new BigDecimal("60.00"), MatchGrade.RECOMMENDED,
                null, null, null, null, null, null, EligibilityStatus.ELIGIBLE, "[]", LocalDateTime.now()));
        entityManager.clear();

        BidSearchCondition condition = new BidSearchCondition(
                null, null, null, null, null, null, null, company.getId(), BidSortType.SCORE);

        // when
        Page<BidNoticeSummaryResponse> page = bidNoticeRepository.search(condition, PageRequest.of(0, 20));

        // then
        assertThat(page.getContent()).extracting(BidNoticeSummaryResponse::id)
                .containsExactly(matchedBid.getId(), unmatchedBid.getId());
    }

    @Test
    @DisplayName("sort=score 정렬 시 점수가 같으면 publishedAt 내림차순으로 안정적으로 정렬된다")
    void sort_score가_동점일때_publishedAt으로_보조정렬된다() {
        // given
        BidNotice olderBid = entityManager.persistAndFlush(createBid("20250109"));
        BidNotice newerBid = entityManager.persistAndFlush(createBid("20250110"));
        Company company = createCompany("owner6@bidradar.com");
        entityManager.persistAndFlush(BidMatchResult.create(
                olderBid, company, new BigDecimal("70.00"), MatchGrade.RECOMMENDED,
                null, null, null, null, null, null, EligibilityStatus.ELIGIBLE, "[]", LocalDateTime.now()));
        entityManager.persistAndFlush(BidMatchResult.create(
                newerBid, company, new BigDecimal("70.00"), MatchGrade.RECOMMENDED,
                null, null, null, null, null, null, EligibilityStatus.ELIGIBLE, "[]", LocalDateTime.now()));
        entityManager.clear();

        BidSearchCondition condition = new BidSearchCondition(
                null, null, null, null, null, null, null, company.getId(), BidSortType.SCORE);

        // when
        Page<BidNoticeSummaryResponse> page = bidNoticeRepository.search(condition, PageRequest.of(0, 20));

        // then
        assertThat(page.getContent()).extracting(BidNoticeSummaryResponse::id)
                .containsExactly(newerBid.getId(), olderBid.getId());
    }

    @Test
    @DisplayName("sort=score 정렬 시 점수와 publishedAt이 모두 같으면 id로 결정적으로 정렬된다")
    void sort_score가_publishedAt까지_동점일때_id로_보조정렬된다() {
        // given
        LocalDateTime samePublishedAt = LocalDateTime.now();
        BidNotice firstBid = entityManager.persistAndFlush(createBid("20250111", samePublishedAt));
        BidNotice secondBid = entityManager.persistAndFlush(createBid("20250112", samePublishedAt));
        Company company = createCompany("owner7@bidradar.com");
        entityManager.persistAndFlush(BidMatchResult.create(
                firstBid, company, new BigDecimal("70.00"), MatchGrade.RECOMMENDED,
                null, null, null, null, null, null, EligibilityStatus.ELIGIBLE, "[]", LocalDateTime.now()));
        entityManager.persistAndFlush(BidMatchResult.create(
                secondBid, company, new BigDecimal("70.00"), MatchGrade.RECOMMENDED,
                null, null, null, null, null, null, EligibilityStatus.ELIGIBLE, "[]", LocalDateTime.now()));
        entityManager.clear();

        BidSearchCondition condition = new BidSearchCondition(
                null, null, null, null, null, null, null, company.getId(), BidSortType.SCORE);

        // when
        Page<BidNoticeSummaryResponse> page = bidNoticeRepository.search(condition, PageRequest.of(0, 20));

        // then
        assertThat(page.getContent()).extracting(BidNoticeSummaryResponse::id)
                .containsExactly(secondBid.getId(), firstBid.getId());
    }

    @Test
    @DisplayName("점수 없음(SUCCESS, 총점·등급 null)은 목록에 그대로 나오고, 점수순에서 맨 뒤이며 등급 필터에는 걸리지 않는다")
    void 점수없음은_점수순_맨뒤이고_등급필터에_안걸린다() {
        // given: 점수 없음 공고가 가장 최근 공고여도 점수순에서는 뒤로 간다
        LocalDateTime now = LocalDateTime.now();
        BidNotice highBid = entityManager.persistAndFlush(createBid("20250121", now.minusDays(2)));
        BidNotice lowBid = entityManager.persistAndFlush(createBid("20250122", now.minusDays(1)));
        BidNotice noScoreBid = entityManager.persistAndFlush(createBid("20250123", now));
        Company company = createCompany("owner-noscore@bidradar.com");
        entityManager.persistAndFlush(BidMatchResult.create(
                highBid, company, new BigDecimal("70.00"), MatchGrade.RECOMMENDED,
                null, null, null, null, null, null, EligibilityStatus.ELIGIBLE, "[]", now));
        entityManager.persistAndFlush(BidMatchResult.create(
                lowBid, company, new BigDecimal("40.00"), MatchGrade.NEED_REVIEW,
                null, null, null, null, null, null, EligibilityStatus.ELIGIBLE, "[]", now));
        entityManager.persistAndFlush(BidMatchResult.create(
                noScoreBid, company, null, null,
                null, null, null, null, null, null, EligibilityStatus.ELIGIBLE, "[]", now));
        entityManager.clear();

        // when
        Page<BidNoticeSummaryResponse> byScore = bidNoticeRepository.search(new BidSearchCondition(
                null, null, null, null, null, null, null, company.getId(), BidSortType.SCORE), PageRequest.of(0, 20));
        Page<BidNoticeSummaryResponse> needReview = bidNoticeRepository.search(new BidSearchCondition(
                null, null, null, null, null, MatchGrade.NEED_REVIEW, null, company.getId(), BidSortType.LATEST),
                PageRequest.of(0, 20));

        // then
        assertThat(byScore.getContent()).extracting(BidNoticeSummaryResponse::id)
                .containsExactly(highBid.getId(), lowBid.getId(), noScoreBid.getId());
        BidNoticeSummaryResponse noScore = byScore.getContent().get(2);
        assertThat(noScore.matchResult()).isNotNull();
        assertThat(noScore.matchResult().status()).isEqualTo(BidMatchResultStatus.SUCCESS);
        assertThat(noScore.matchResult().totalScore()).isNull();
        assertThat(noScore.matchResult().displayText()).isNull();
        assertThat(needReview.getContent()).extracting(BidNoticeSummaryResponse::id).containsExactly(lowBid.getId());
    }

    @Test
    @DisplayName("적합도순은 가능·확인 필요를 점수순으로 놓고, 점수 없음·계산 전·실패 다음에 참가 불가를 맨 뒤에 둔다")
    void 적합도순에서_참가불가는_맨뒤다() {
        // given
        EligibilityBids bids = persistEligibilityBids("owner-elig-sort@bidradar.com");

        // when
        List<Long> byScore = searchIds(bids.companyId(), null, null, BidSortType.SCORE);
        List<Long> byLatest = searchIds(bids.companyId(), null, null, BidSortType.LATEST);

        // then
        assertThat(byScore).containsExactly(
                bids.check(), bids.eligible(), bids.failed(), bids.notCalculated(), bids.ineligible());
        assertThat(byLatest).containsExactly(
                bids.ineligible(), bids.failed(), bids.notCalculated(), bids.eligible(), bids.check());
    }

    @Test
    @DisplayName("\"참가 가능만\"은 참가 가능 공고만, \"참가 불가 제외\"는 불가만 빼고 계산 전·실패 공고를 남긴다")
    void 참가자격_필터가_동작한다() {
        // given
        EligibilityBids bids = persistEligibilityBids("owner-elig-filter@bidradar.com");

        // when // then
        assertThat(searchIds(bids.companyId(), null, EligibilityFilter.ELIGIBLE_ONLY, BidSortType.LATEST))
                .containsExactly(bids.eligible());
        assertThat(searchIds(bids.companyId(), null, EligibilityFilter.EXCLUDE_INELIGIBLE, BidSortType.LATEST))
                .containsExactly(bids.failed(), bids.notCalculated(), bids.eligible(), bids.check());
    }

    @Test
    @DisplayName("등급 필터와 자격 필터를 함께 쓰면 둘 다 만족하는 공고만 나오고 건수도 맞는다")
    void 등급과_자격_필터를_함께_쓴다() {
        // given: 추천 등급은 확인 필요 공고와 참가 가능 공고 2건
        EligibilityBids bids = persistEligibilityBids("owner-elig-grade@bidradar.com");

        // when
        Page<BidNoticeSummaryResponse> page = bidNoticeRepository.search(new BidSearchCondition(
                "자격검색", null, null, null, null, MatchGrade.RECOMMENDED, EligibilityFilter.ELIGIBLE_ONLY,
                bids.companyId(), BidSortType.LATEST), PageRequest.of(0, 1));

        // then
        assertThat(page.getContent()).extracting(BidNoticeSummaryResponse::id).containsExactly(bids.eligible());
        assertThat(page.getContent().get(0).matchResult().eligibility()).isEqualTo(EligibilityStatus.ELIGIBLE);
        assertThat(page.getTotalElements()).isEqualTo(1);
    }

    private record EligibilityBids(Long companyId, Long ineligible, Long failed, Long notCalculated, Long eligible,
                                   Long check) {}

    /** 최신순: 참가 불가(100점), 계산 실패, 계산 전, 참가 가능(60점), 확인 필요(70점) */
    private EligibilityBids persistEligibilityBids(String email) {
        LocalDateTime now = LocalDateTime.now();
        BidNotice ineligible = persistEligibilityBid(now);
        BidNotice failed = persistEligibilityBid(now.minusDays(1));
        BidNotice notCalculated = persistEligibilityBid(now.minusDays(2));
        BidNotice eligible = persistEligibilityBid(now.minusDays(3));
        BidNotice check = persistEligibilityBid(now.minusDays(4));
        Company company = createCompany(email);
        persistResult(ineligible, company, "100.00", MatchGrade.STRONG_REVIEW, EligibilityStatus.INELIGIBLE);
        persistResult(eligible, company, "60.00", MatchGrade.RECOMMENDED, EligibilityStatus.ELIGIBLE);
        persistResult(check, company, "70.00", MatchGrade.RECOMMENDED, EligibilityStatus.NEEDS_CHECK);
        entityManager.persistAndFlush(BidMatchResult.createFailed(failed, company, "오류", now));
        entityManager.clear();
        return new EligibilityBids(company.getId(), ineligible.getId(), failed.getId(), notCalculated.getId(),
                eligible.getId(), check.getId());
    }

    private BidNotice persistEligibilityBid(LocalDateTime publishedAt) {
        return entityManager.persistAndFlush(BidNotice.create(new BidNoticeCreateCommand(
                "ELIG-" + System.nanoTime(), "G2B", "자격검색 공고", "국토교통부",
                50_000_000L, "서울특별시", "일반경쟁", "일반계약", null, null,
                publishedAt, null, LocalDateTime.now().plusDays(10), null, null, null, 0, false)));
    }

    private void persistResult(BidNotice bid, Company company, String score, MatchGrade grade, EligibilityStatus eligibility) {
        entityManager.persistAndFlush(BidMatchResult.create(
                bid, company, new BigDecimal(score), grade,
                null, null, null, null, null, null, eligibility, "[]", LocalDateTime.now()));
    }

    private List<Long> searchIds(Long companyId, MatchGrade grade, EligibilityFilter eligibility, BidSortType sort) {
        return bidNoticeRepository.search(new BidSearchCondition(
                        "자격검색", null, null, null, null, grade, eligibility, companyId, sort), PageRequest.of(0, 20))
                .getContent().stream().map(BidNoticeSummaryResponse::id).toList();
    }

    @Test
    @DisplayName("시·도로 검색하면 시·도만 적힌 공고와 그 시·도의 시·군·구 공고가 나오고, 다른 시·도와 지역이 빈 공고는 빠진다")
    void 시도로_검색하면_시군구_공고도_나온다() {
        // given
        persistRegionBids("R-1", "경기도", "R-2", "경기도 수원시", "R-3", "서울특별시 강남구", "R-4", "", "R-5", null);

        // when
        Page<BidNoticeSummaryResponse> page = searchRegion("경기도");

        // then
        assertThat(page.getContent()).extracting(BidNoticeSummaryResponse::title)
                .containsExactlyInAnyOrder("지역검색 R-1", "지역검색 R-2");
        assertThat(page.getTotalElements()).isEqualTo(2);
    }

    @Test
    @DisplayName("현재 이름으로 검색하면 옛 이름으로 적힌 공고도 나온다")
    void 현재_이름으로_검색하면_옛_이름_공고도_나온다() {
        // given
        persistRegionBids("R-1", "강원도 춘천시", "R-2", "강원특별자치도", "R-3", "광주광역시 북구", "R-4", "전라남도 여수시",
                "R-5", "전남광주통합특별시 목포시");

        // when // then
        assertThat(searchRegion("강원특별자치도").getContent()).extracting(BidNoticeSummaryResponse::title)
                .containsExactlyInAnyOrder("지역검색 R-1", "지역검색 R-2");
        assertThat(searchRegion("전남광주통합특별시").getContent()).extracting(BidNoticeSummaryResponse::title)
                .containsExactlyInAnyOrder("지역검색 R-3", "지역검색 R-4", "지역검색 R-5");
    }

    @Test
    @DisplayName("옛 이름으로 검색해도 현재 이름으로 검색한 것과 같다")
    void 옛_이름으로_검색해도_현재_이름과_같다() {
        // given
        persistRegionBids("R-1", "강원도 춘천시", "R-2", "강원특별자치도 원주시");

        // when // then
        assertThat(searchRegion("강원도").getContent()).extracting(BidNoticeSummaryResponse::title)
                .containsExactlyInAnyOrder("지역검색 R-1", "지역검색 R-2");
    }

    @Test
    @DisplayName("지역 값에 패턴 문자가 있어도 글자 그대로 비교해 다른 공고가 섞이지 않는다")
    void 지역_값의_패턴_문자는_글자로_비교한다() {
        // given
        persistRegionBids("R-1", "경기도 수원시", "R-2", "서울특별시");

        // when // then
        assertThat(searchRegion("%").getContent()).isEmpty();
        assertThat(searchRegion("_").getContent()).isEmpty();
        assertThat(searchRegion("경기_").getContent()).isEmpty();
    }

    @Test
    @DisplayName("지역 조건을 키워드와 함께 쓰면 건수와 페이지가 실제 결과와 맞는다")
    void 지역과_키워드를_함께_쓰면_건수가_맞는다() {
        // given
        persistRegionBids("R-1", "경기도", "R-2", "경기도 수원시", "R-3", "경기도 성남시", "R-4", "충청남도 천안시");

        // when
        Page<BidNoticeSummaryResponse> page = bidNoticeRepository.search(
                new BidSearchCondition("지역검색", "경기도", null, null, null, null, null, null, BidSortType.LATEST),
                PageRequest.of(0, 2));

        // then
        assertThat(page.getContent()).hasSize(2);
        assertThat(page.getTotalElements()).isEqualTo(3);
        assertThat(page.getTotalPages()).isEqualTo(2);
    }

    /** 다른 테스트가 남긴 공고와 섞이지 않게 제목에 "지역검색"을 붙이고 키워드로 함께 거른다. 인자는 (번호, 지역) 쌍 */
    private void persistRegionBids(String... idAndRegion) {
        for (int i = 0; i < idAndRegion.length; i += 2) {
            entityManager.persist(BidNotice.create(new BidNoticeCreateCommand(
                    "REGION-" + idAndRegion[i] + "-" + System.nanoTime(), "G2B", "지역검색 " + idAndRegion[i], "국토교통부",
                    50_000_000L, idAndRegion[i + 1], "일반경쟁", "일반계약", null, null,
                    LocalDateTime.now(), null, LocalDateTime.now().plusDays(10), null, null, null, 0, false)));
        }
        entityManager.flush();
        entityManager.clear();
    }

    private Page<BidNoticeSummaryResponse> searchRegion(String region) {
        return bidNoticeRepository.search(
                new BidSearchCondition("지역검색", region, null, null, null, null, null, null, BidSortType.LATEST),
                PageRequest.of(0, 20));
    }

    private BidNotice createBid(String externalNoticeId) {
        return createBid(externalNoticeId, LocalDateTime.now());
    }

    private BidNotice createBid(String externalNoticeId, LocalDateTime publishedAt) {
        return BidNotice.create(new BidNoticeCreateCommand(
                externalNoticeId, "G2B", "테스트 공고 " + externalNoticeId, "국토교통부",
                50_000_000L, "서울특별시", "일반경쟁", "일반계약", null, null,
                publishedAt, null, LocalDateTime.now().plusDays(10), null, null, null, 0, false));
    }

    private Company createCompany(String email) {
        User user = entityManager.persistAndFlush(User.create(email, "hash", "홍길동"));
        return entityManager.persistAndFlush(Company.create(user, "테스트 회사"));
    }
}
