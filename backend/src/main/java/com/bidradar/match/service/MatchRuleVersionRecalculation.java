package com.bidradar.match.service;

import com.bidradar.company.domain.Company;
import com.bidradar.company.repository.CompanyRepository;
import com.bidradar.match.domain.MatchRuleVersion;
import com.bidradar.match.repository.BidMatchResultRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * 채점 규칙이 바뀐 뒤 서버가 시작되면, 예전 규칙 버전으로 계산된 결과가 있는 회사를 차례로 다시 계산한다 (Issue #92).
 * 회사마다 프로필 저장 때와 같은 재계산 잠금을 얻고 돌기 때문에, 그동안 프로필 화면에는 "재계산 중"이 보이고
 * 기존 결과는 새 결과로 바뀌기 전까지 그대로 남는다.
 *
 * <p>다른 재계산이 잠금을 쥐고 있으면 그 회사는 건너뛰고 잠시 뒤 다시 확인한다. 그 재계산이 끝나면 새 버전으로
 * 저장돼 대상에서 빠지고, 이전 실행에서 남은 잠금이면 5분 뒤 낡은 잠금이 되어 가져올 수 있다.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.match.rule-version-recalculation.enabled", havingValue = "true", matchIfMissing = true)
public class MatchRuleVersionRecalculation {

    static final int MAX_ROUNDS = 10;
    private static final Duration DEFAULT_RETRY_DELAY = Duration.ofMinutes(1);

    private final BidMatchResultRepository bidMatchResultRepository;
    private final CompanyRepository companyRepository;
    private final MatchCalculationStatusCoordinator matchCalculationStatusCoordinator;
    private final CompanyMatchRecalculator companyMatchRecalculator;
    private final Duration retryDelay;

    @Autowired
    public MatchRuleVersionRecalculation(BidMatchResultRepository bidMatchResultRepository,
                                         CompanyRepository companyRepository,
                                         MatchCalculationStatusCoordinator matchCalculationStatusCoordinator,
                                         CompanyMatchRecalculator companyMatchRecalculator) {
        this(bidMatchResultRepository, companyRepository, matchCalculationStatusCoordinator, companyMatchRecalculator,
                DEFAULT_RETRY_DELAY);
    }

    MatchRuleVersionRecalculation(BidMatchResultRepository bidMatchResultRepository,
                                  CompanyRepository companyRepository,
                                  MatchCalculationStatusCoordinator matchCalculationStatusCoordinator,
                                  CompanyMatchRecalculator companyMatchRecalculator,
                                  Duration retryDelay) {
        this.bidMatchResultRepository = bidMatchResultRepository;
        this.companyRepository = companyRepository;
        this.matchCalculationStatusCoordinator = matchCalculationStatusCoordinator;
        this.companyMatchRecalculator = companyMatchRecalculator;
        this.retryDelay = retryDelay;
    }

    /** 서버 기동을 막지 않도록 별도 스레드 하나에서 돈다. 회사는 그 스레드에서 차례로 계산한다 */
    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        Thread.ofPlatform()
                .name("match-rule-version-recalc")
                .daemon(true)
                .start(this::run);
    }

    void run() {
        try {
            for (int round = 1; round <= MAX_ROUNDS; round++) {
                List<Long> companyIds = bidMatchResultRepository.findCompanyIdsWithRuleVersionBelow(MatchRuleVersion.CURRENT);
                if (companyIds.isEmpty()) {
                    if (round > 1) {
                        log.info("채점 규칙 버전 재계산 완료: version={}", MatchRuleVersion.CURRENT);
                    }
                    return;
                }
                log.info("채점 규칙 버전 재계산 시작: version={}, round={}, 대상 회사 {}곳",
                        MatchRuleVersion.CURRENT, round, companyIds.size());

                boolean skipped = false;
                for (Long companyId : companyIds) {
                    skipped |= !recalculate(companyId);
                }
                if (!skipped) {
                    continue; // 다시 조회해 남은 게 없는지 확인한다
                }
                Thread.sleep(retryDelay.toMillis());
            }
            log.warn("채점 규칙 버전 재계산을 {}번 시도했지만 다른 재계산과 겹쳐 예전 버전 결과가 남음. 다음 기동 때 다시 시도한다",
                    MAX_ROUNDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("채점 규칙 버전 재계산이 중단됨");
        } catch (Exception e) {
            log.error("채점 규칙 버전 재계산 실패. 다음 기동 때 다시 시도한다", e);
        }
    }

    /** @return 이번에 처리(또는 회사 없음으로 정리)했으면 true, 다른 재계산과 겹쳐 건너뛰었으면 false */
    private boolean recalculate(Long companyId) {
        Company company = companyRepository.findById(companyId).orElse(null);
        if (company == null) {
            return true;
        }
        Optional<String> lockToken = matchCalculationStatusCoordinator.tryAcquireLock(company);
        if (lockToken.isEmpty()) {
            log.info("다른 재계산이 진행 중이라 잠시 뒤 다시 확인: companyId={}", companyId);
            return false;
        }
        log.info("채점 규칙 버전 재계산: companyId={}", companyId);
        companyMatchRecalculator.recalculate(companyId, lockToken.get());
        log.info("채점 규칙 버전 재계산 끝: companyId={}", companyId);
        return true;
    }
}
