package com.bidradar.match.service;

import com.bidradar.bid.domain.BidNotice;
import com.bidradar.bid.repository.BidNoticeRepository;
import com.bidradar.company.domain.Company;
import com.bidradar.company.domain.CompanyBidPreference;
import com.bidradar.company.repository.CompanyBidPreferenceRepository;
import com.bidradar.company.repository.CompanyBusinessAreaRepository;
import com.bidradar.company.repository.CompanyLicenseRepository;
import com.bidradar.company.repository.CompanyRepository;
import com.bidradar.company.repository.CompanyTechTagRepository;
import com.bidradar.match.domain.BidMatchResult;
import com.bidradar.match.repository.BidMatchResultRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class MatchCalculationService {

    private final CompanyTechTagRepository companyTechTagRepository;
    private final CompanyBusinessAreaRepository companyBusinessAreaRepository;
    private final CompanyBidPreferenceRepository companyBidPreferenceRepository;
    private final CompanyLicenseRepository companyLicenseRepository;
    private final BidMatchResultRepository bidMatchResultRepository;
    private final MatchingEngine matchingEngine;
    private final BidNoticeRepository bidNoticeRepository;
    private final CompanyRepository companyRepository;
    private final Clock clock;

    /**
     * 계산이 실패했을 때 실패 사실을 기록한다. 실패한 계산이 시작된 뒤 다른 계산이 성공해 저장했으면 그 결과를 둔다
     * (Issue #53). {@code MatchCalculationStatusCoordinator.markFailedIfOwner()}가 heartbeat(락 확인)와 이 저장을
     * 하나의 트랜잭션으로 묶기 위해 REQUIRED로 참여하는 것에 의존하므로, propagation을 REQUIRES_NEW로 바꾸지 않는다.
     *
     * @param attemptStartedAt 실패한 계산을 시작한 시각
     */
    @Transactional
    public void markFailed(BidNotice bid, Company company, String errorMessage, LocalDateTime attemptStartedAt) {
        lockPair(bid.getId(), company.getId());
        Optional<BidMatchResult> existing = bidMatchResultRepository.findByBidNoticeIdAndCompanyId(bid.getId(), company.getId());
        if (existing.isPresent() && existing.get().isSuccessCalculatedSince(attemptStartedAt)) {
            log.info("실패한 계산보다 나중에 성공한 결과가 있어 실패를 기록하지 않음: bidNoticeId={}, companyId={}",
                    bid.getId(), company.getId());
            return;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        BidMatchResult matchResult = existing
                .map(result -> {
                    result.markFailed(errorMessage, now);
                    return result;
                })
                .orElseGet(() -> BidMatchResult.createFailed(
                        bidNoticeRepository.getReferenceById(bid.getId()),
                        companyRepository.getReferenceById(company.getId()), errorMessage, now));
        bidMatchResultRepository.save(matchResult);
    }

    /**
     * 공고×회사 조합을 잠근 뒤 공고와 회사를 DB에서 다시 읽어 계산한다 (Issue #53). 넘겨받은 객체는 몇 분 전에
     * 읽어 둔 것일 수 있어(재계산은 목록을 먼저 읽고 차례로 돈다) ID로만 쓴다. 같은 조합의 계산이 차례로
     * 저장되고 나중에 저장하는 쪽이 더 새로운 값을 읽으므로, 마지막 결과가 가장 최근 입력으로 계산한 결과다.
     */
    @Transactional
    public void calculateAndSave(BidNotice bid, Company company) {
        lockPair(bid.getId(), company.getId());
        BidNotice currentBid = bidNoticeRepository.findById(bid.getId())
                .orElseThrow(() -> new IllegalStateException("공고가 없습니다: bidNoticeId=" + bid.getId()));
        Company currentCompany = companyRepository.findById(company.getId())
                .orElseThrow(() -> new IllegalStateException("회사가 없습니다: companyId=" + company.getId()));

        CompanyProfileContext profile = buildProfile(currentCompany);
        MatchCalculationResult result = matchingEngine.calculate(currentBid, currentCompany, profile);
        LocalDateTime now = LocalDateTime.now(clock);

        BidMatchResult matchResult = bidMatchResultRepository
                .findByBidNoticeIdAndCompanyId(currentBid.getId(), currentCompany.getId())
                .map(existing -> {
                    existing.update(
                            result.totalScore(), result.grade(),
                            result.scoreTech(), result.scoreRegion(), result.scoreBudget(), result.scoreBusiness(),
                            result.matchedKeywords(), result.scoreReason(),
                            result.eligibility(), result.eligibilityChecks(), now
                    );
                    return existing;
                })
                .orElseGet(() -> BidMatchResult.create(
                        currentBid, currentCompany,
                        result.totalScore(), result.grade(),
                        result.scoreTech(), result.scoreRegion(), result.scoreBudget(), result.scoreBusiness(),
                        result.matchedKeywords(), result.scoreReason(),
                        result.eligibility(), result.eligibilityChecks(), now
                ));
        bidMatchResultRepository.save(matchResult);
    }

    private void lockPair(Long bidNoticeId, Long companyId) {
        bidMatchResultRepository.lockPair(lockKey(bidNoticeId), lockKey(companyId));
    }

    /** advisory lock 키는 int 두 개라 ID를 int 범위로 접는다. 겹쳐도 잠깐 더 기다릴 뿐이다 */
    private static int lockKey(Long id) {
        return (int) Math.floorMod(id, (long) Integer.MAX_VALUE);
    }

    private CompanyProfileContext buildProfile(Company company) {
        Set<String> techTagNames = companyTechTagRepository.findByCompanyId(company.getId()).stream()
                .map(companyTechTag -> companyTechTag.getTechTag().getName())
                .collect(Collectors.toSet());
        Set<String> businessAreaNames = companyBusinessAreaRepository.findByCompanyId(company.getId()).stream()
                .map(companyBusinessArea -> companyBusinessArea.getBusinessArea().getName())
                .collect(Collectors.toSet());
        Set<String> licenseCodes = companyLicenseRepository.findByCompanyIdOrderByIdAsc(company.getId()).stream()
                .map(companyLicense -> companyLicense.getLicenseCode().getCode())
                .collect(Collectors.toSet());
        CompanyBidPreference preference = companyBidPreferenceRepository.findByCompanyId(company.getId()).orElse(null);

        return new CompanyProfileContext(
                techTagNames,
                businessAreaNames,
                preference == null ? null : preference.getPreferredRegions(),
                preference == null ? null : preference.getBudgetMin(),
                preference == null ? null : preference.getBudgetMax(),
                preference == null ? null : preference.getDeadlineMinDays(),
                preference == null ? null : preference.getPreferredBidTypes(),
                preference == null ? null : preference.getPreferredContractTypes(),
                licenseCodes
        );
    }
}
