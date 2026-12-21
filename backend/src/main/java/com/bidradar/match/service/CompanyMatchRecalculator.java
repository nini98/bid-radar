package com.bidradar.match.service;

import com.bidradar.bid.domain.BidNotice;
import com.bidradar.bid.repository.BidNoticeRepository;
import com.bidradar.company.domain.Company;
import com.bidradar.company.repository.CompanyRepository;
import com.bidradar.match.domain.MatchCalculationStatusType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 한 회사의 전체 공고 적합도를 다시 계산한다. 호출 전에 회사 재계산 잠금을 얻어 토큰을 넘겨야 하고,
 * 끝나면 잠금 상태를 DONE/FAILED로 기록한다. 프로필 저장·재시도(비동기)와 서버 시작 시 규칙 버전
 * 재계산(Issue #92)이 같이 쓴다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CompanyMatchRecalculator {

    private final CompanyRepository companyRepository;
    private final BidNoticeRepository bidNoticeRepository;
    private final MatchCalculationStatusCoordinator matchCalculationStatusCoordinator;
    private final Clock clock;

    public void recalculate(Long companyId, String lockToken) {
        try {
            Company company = companyRepository.findById(companyId).orElse(null);
            if (company == null) {
                log.warn("재계산 대상 회사를 찾을 수 없음: companyId={}", companyId);
                matchCalculationStatusCoordinator.finish(companyId, lockToken, MatchCalculationStatusType.FAILED);
                return;
            }

            List<BidNotice> bids = bidNoticeRepository.findAll();
            for (BidNotice bid : bids) {
                boolean stillOwner;
                LocalDateTime attemptStartedAt = LocalDateTime.now(clock);
                try {
                    stillOwner = matchCalculationStatusCoordinator.calculateAndSaveIfOwner(bid, company, lockToken);
                } catch (Exception e) {
                    log.error("재계산 실패: bidNoticeId={}, companyId={}", bid.getId(), company.getId(), e);
                    // 실패 기록 저장 자체가 또 실패해도 이 예외가 for문을 끊고 나머지 공고 처리를
                    // 막아버리면 안 되므로 별도로 잡는다 (Issue #40).
                    boolean failedRecordOwner;
                    try {
                        failedRecordOwner = matchCalculationStatusCoordinator.markFailedIfOwner(
                                bid, company, lockToken, buildErrorMessage(e), attemptStartedAt);
                    } catch (Exception saveException) {
                        log.error("매칭 실패 상태 저장도 실패: bidNoticeId={}, companyId={}, 원본예외={}",
                                bid.getId(), company.getId(), e.toString(), saveException);
                        continue;
                    }
                    if (!failedRecordOwner) {
                        log.warn("다른 재계산 작업에 락을 넘겨줘 실행을 중단함(실패 기록 시점): companyId={}", companyId);
                        return;
                    }
                    continue;
                }
                if (!stillOwner) {
                    log.warn("다른 재계산 작업에 락을 넘겨줘 실행을 중단함: companyId={}", companyId);
                    return;
                }
            }
            matchCalculationStatusCoordinator.finish(companyId, lockToken, MatchCalculationStatusType.DONE);
        } catch (Exception e) {
            log.error("회사 매칭 재계산 배치 실패: companyId={}", companyId, e);
            matchCalculationStatusCoordinator.finish(companyId, lockToken, MatchCalculationStatusType.FAILED);
        }
    }

    private String buildErrorMessage(Exception e) {
        return e.getMessage() != null
                ? e.getClass().getSimpleName() + ": " + e.getMessage()
                : e.getClass().getSimpleName();
    }
}
