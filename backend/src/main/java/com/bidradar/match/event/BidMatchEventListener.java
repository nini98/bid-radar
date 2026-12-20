package com.bidradar.match.event;

import com.bidradar.bid.domain.BidNotice;
import com.bidradar.bid.event.BidNoticesCollectedEvent;
import com.bidradar.bid.repository.BidNoticeRepository;
import com.bidradar.company.domain.Company;
import com.bidradar.company.repository.CompanyRepository;
import com.bidradar.match.service.MatchCalculationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 수집이 한 날짜의 저장을 마치면 바뀐 공고를 모든 회사에 대해 다시 계산한다.
 * 수집 스레드에서 차례로 돈다. 공고마다 스레드풀에 작업을 넣으면 대량 수집에서 대기열이 넘쳐
 * 거부되므로(Issue #80) 스레드풀을 쓰지 않는다. 스레드풀은 회사 프로필 재계산이 쓴다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BidMatchEventListener {

    /** 공고를 한 번에 읽는 개수. 하루치(약 1,600건)를 한 쿼리의 IN 목록으로 보내지 않게 나눈다 */
    private static final int LOAD_CHUNK_SIZE = 500;

    private final BidNoticeRepository bidNoticeRepository;
    private final CompanyRepository companyRepository;
    private final MatchCalculationService matchCalculationService;
    private final Clock clock;

    /** 어떤 오류도 수집으로 넘기지 않는다. 수집의 저장 결과와 전날 수집 완료 판단은 재계산과 무관하다 */
    @EventListener
    public void handle(BidNoticesCollectedEvent event) {
        try {
            recalculate(event);
        } catch (Exception e) {
            log.error("적합도 재계산 중단: date={}, 공고={}건", event.date(), event.externalNoticeIds().size(), e);
        }
    }

    private void recalculate(BidNoticesCollectedEvent event) {
        List<String> noticeIds = event.externalNoticeIds().stream().distinct().toList();
        if (noticeIds.isEmpty()) {
            log.info("적합도 재계산: date={}, 공고=0건", event.date());
            return;
        }
        List<Company> companies = companyRepository.findAll();
        if (companies.isEmpty()) {
            log.info("적합도 재계산 건너뜀(회사 없음): date={}, 공고={}건", event.date(), noticeIds.size());
            return;
        }

        long startedAt = System.currentTimeMillis();
        int bidCount = 0;
        int failedCount = 0;
        for (int from = 0; from < noticeIds.size(); from += LOAD_CHUNK_SIZE) {
            List<String> chunk = noticeIds.subList(from, Math.min(from + LOAD_CHUNK_SIZE, noticeIds.size()));
            for (BidNotice bid : bidNoticeRepository.findByExternalNoticeIdIn(chunk)) {
                // 취소된 공고는 목록에 나오지 않으므로 다시 계산하지 않는다
                if (bid.isCanceled()) continue;
                bidCount++;
                for (Company company : companies) {
                    if (!calculate(bid, company)) failedCount++;
                }
            }
        }
        log.info("적합도 재계산 완료: date={}, 공고={}건, 회사={}곳, 실패={}건, 소요={}ms",
                event.date(), bidCount, companies.size(), failedCount, System.currentTimeMillis() - startedAt);
    }

    /** 실패하면 그 조합만 FAILED로 기록하고 false. 실패 기록이 또 실패해도 다음 조합은 계속한다 (Issue #40) */
    private boolean calculate(BidNotice bid, Company company) {
        LocalDateTime attemptStartedAt = LocalDateTime.now(clock);
        try {
            matchCalculationService.calculateAndSave(bid, company);
            return true;
        } catch (Exception e) {
            log.error("매칭 계산 실패: bidNoticeId={}, companyId={}", bid.getId(), company.getId(), e);
            try {
                matchCalculationService.markFailed(bid, company, buildErrorMessage(e), attemptStartedAt);
            } catch (Exception saveException) {
                log.error("매칭 실패 상태 저장도 실패: bidNoticeId={}, companyId={}, 원본예외={}",
                        bid.getId(), company.getId(), e.toString(), saveException);
            }
            return false;
        }
    }

    private String buildErrorMessage(Exception e) {
        return e.getMessage() != null
                ? e.getClass().getSimpleName() + ": " + e.getMessage()
                : e.getClass().getSimpleName();
    }
}
