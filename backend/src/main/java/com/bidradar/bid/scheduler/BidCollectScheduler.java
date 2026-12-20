package com.bidradar.bid.scheduler;

import com.bidradar.bid.service.BidCollectorService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;

/**
 * 매시 정각에 오늘 공고를 수집한다. 그날 첫 실행에서는 전날 공고를 먼저 다시 수집해
 * 전날 마지막 실행 뒤에 등록된 공고와, 전날 받지 못한 참가가능지역·면허제한을 채운다.
 * 전날 수집은 제한 정보까지 모두 받을 때까지 그날 실행마다 다시 시도한다.
 *
 * <p>오늘과 전날 수집을 한 작업에서 차례로 실행하므로 두 수집이 동시에 같은 공고를 저장하지 않는다.
 * 같은 작업은 이전 실행이 끝나기 전에 다시 시작되지 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BidCollectScheduler {

    private final BidCollectorService bidCollectorService;
    private final Clock clock;

    /** 전날 수집을 마친 날짜. 서버를 다시 켜면 비어 있어 전날을 한 번 더 받는다 (같은 공고는 중복 저장되지 않는다) */
    private volatile LocalDate previousDayCompletedOn;

    @Scheduled(cron = "${app.g2b.cron}", zone = "Asia/Seoul")
    public void collect() {
        LocalDate today = LocalDate.now(clock);
        if (!today.equals(previousDayCompletedOn) && collect(today.minusDays(1), "전날 재수집")) {
            previousDayCompletedOn = today;
        }
        collect(today, "오늘 수집");
    }

    /** @return 공고와 제한 정보를 모두 받았으면 true */
    private boolean collect(LocalDate date, String label) {
        log.info("G2B 공고 수집 시작({}): date={}", label, date);
        try {
            return bidCollectorService.collect(date);
        } catch (Exception e) {
            log.error("G2B 공고 수집 실패({}): date={}", label, date, e);
            return false;
        }
    }
}
