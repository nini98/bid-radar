package com.bidradar.bid.service;

import com.bidradar.bid.domain.LicenseRestrictions;
import com.bidradar.bid.event.BidNoticesCollectedEvent;
import com.bidradar.bid.infra.G2bApiClient;
import com.bidradar.bid.infra.dto.G2bNoticeItem;
import com.bidradar.bid.service.BidNoticeProcessor.ProcessResult;
import com.bidradar.code.service.CodeService;
import com.bidradar.config.G2bProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

@Slf4j
@Service
@RequiredArgsConstructor
public class BidCollectorService {

    private final G2bApiClient g2bApiClient;
    private final BidNoticeProcessor processor;
    private final G2bNoticeMapper g2bNoticeMapper;
    private final CodeService codeService;
    private final G2bProperties properties;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 그날 공고를 수집한다. 공고 목록을 받지 못하면 예외를 던진다.
     *
     * @return 참가가능지역과 면허제한까지 모두 받고 모든 공고를 저장했으면 true. false면 저장하지 못한 공고나
     *         "정보 없음"으로 남은 항목이 있으므로, 같은 날짜를 다시 수집해야 채워진다
     */
    public boolean collect(LocalDate date) {
        List<G2bNoticeItem> items = new ArrayList<>();
        items.addAll(g2bApiClient.fetchConstructionNotices(date));
        items.addAll(g2bApiClient.fetchServiceNotices(date));
        items.addAll(g2bApiClient.fetchGoodsNotices(date));

        // 목록을 받은 뒤에 조회한다. 참가 제한 정보는 공고와 함께 등록되므로, 목록에 있는 공고의 정보는 이미 조회된다.
        // 둘은 따로 받는다. 한쪽이 실패해도 다른 쪽은 저장된다
        Map<String, Map<Integer, String>> regionRestrictions = fetchWithRetry("참가가능지역", date,
                () -> g2bNoticeMapper.toRegionRestrictions(g2bApiClient.fetchRegionRestrictions(date)));
        Map<String, Map<Integer, LicenseRestrictions>> licenseRestrictions = fetchWithRetry("면허제한", date,
                () -> g2bNoticeMapper.toLicenseRestrictions(g2bApiClient.fetchLicenseLimits(date)));
        registerLicenseCodes(licenseRestrictions);
        Map<String, Integer> latestOrders = latestOrders(items);
        Map<String, G2bNoticeItem> attachmentSources = attachmentSources(items);

        Map<ProcessResult, Integer> counts = new EnumMap<>(ProcessResult.class);
        int failed = 0;
        int olderOrderRows = 0;
        List<String> changedNoticeIds = new ArrayList<>();
        for (G2bNoticeItem item : items) {
            Integer order = latestOrders.get(item.bidNtceNo());
            // 같은 날 여러 차수가 오면 최신 차수 행만 처리한다. 공고 내용과 참가 제한이 한 번에 최신 차수로 맞춰진다
            if (G2bNoticeMapper.parseOrder(item.bidNtceOrd()) < order) {
                olderOrderRows++;
                continue;
            }
            try {
                NoticeRestrictions restrictions = new NoticeRestrictions(
                        restrictionOf(regionRestrictions, item, order, ""),
                        restrictionOf(licenseRestrictions, item, order, LicenseRestrictions.none()));
                ProcessResult result = processor.process(item, restrictions,
                        attachmentSources.getOrDefault(item.bidNtceNo(), item));
                counts.merge(result, 1, Integer::sum);
                if (result != ProcessResult.SKIPPED) changedNoticeIds.add(item.bidNtceNo());
            } catch (Exception e) {
                failed++;
                log.error("공고 저장 실패: bidNtceNo={}", item.bidNtceNo(), e);
            }
        }

        log.info("G2B 공고 수집 완료: date={}, 신규저장={}, 차수변경={}, 기존공고갱신={}, 변화없음={}, 이전차수행={}, 실패={}, 지역제한수집={}, 면허제한수집={}",
                date, counts.getOrDefault(ProcessResult.SAVED, 0), counts.getOrDefault(ProcessResult.REVISED, 0),
                counts.getOrDefault(ProcessResult.UPDATED, 0), counts.getOrDefault(ProcessResult.SKIPPED, 0),
                olderOrderRows, failed,
                regionRestrictions != null ? "성공" : "실패", licenseRestrictions != null ? "성공" : "실패");
        requestRecalculation(date, changedNoticeIds);
        return regionRestrictions != null && licenseRestrictions != null && failed == 0;
    }

    /**
     * 그날 저장을 마친 뒤 바뀐 공고를 한 번에 다시 계산하게 한다. 공고마다 스레드풀에 작업을 넣으면 대량 수집에서
     * 대기열이 넘쳐 거부되므로(Issue #80) 이 스레드에서 차례로 처리한다. 재계산 오류는 수집 결과에 영향을 주지 않는다.
     */
    private void requestRecalculation(LocalDate date, List<String> changedNoticeIds) {
        try {
            eventPublisher.publishEvent(new BidNoticesCollectedEvent(date, List.copyOf(changedNoticeIds)));
        } catch (Exception e) {
            log.error("적합도 재계산 요청 실패, 수집 결과는 유지한다: date={}, 공고={}건", date, changedNoticeIds.size(), e);
        }
    }

    /**
     * 받은 면허와 허용 업종을 회사가 고를 수 있는 후보에 추가한다. 실패해도 공고 수집은 계속한다
     * (후보는 다음 수집 때 다시 추가된다).
     */
    private void registerLicenseCodes(Map<String, Map<Integer, LicenseRestrictions>> licenseRestrictions) {
        if (licenseRestrictions == null) return;
        Map<String, String> namesByCode = new LinkedHashMap<>();
        licenseRestrictions.values().forEach(byOrder -> byOrder.values()
                .forEach(restrictions -> restrictions.namesByCode().forEach(namesByCode::putIfAbsent)));
        try {
            int added = codeService.registerLicenseCodes(namesByCode);
            log.info("면허 후보 추가: 받은코드={}, 새코드={}", namesByCode.size(), added);
        } catch (Exception e) {
            log.warn("면허 후보 추가 실패, 공고 수집은 계속한다: reason={}", e.getMessage());
        }
    }

    /**
     * 정해진 횟수까지 다시 시도하고, 끝내 받지 못하면 null. 나라장터가 페이지 사이에 같은 행을 다시 주는 실패는
     * 매번 생기지 않아서 다시 받으면 대개 회복된다. null이면 이번 수집의 그 항목은 "정보 없음(채점 제외)"이 된다
     */
    private <T> T fetchWithRetry(String label, LocalDate date, Supplier<T> fetch) {
        int maxAttempts = Math.max(1, properties.getRestrictionMaxAttempts());
        for (int attempt = 1; ; attempt++) {
            try {
                return fetch.get();
            } catch (Exception e) {
                if (attempt >= maxAttempts) {
                    log.warn("G2B {} 수집 실패, 이번 수집의 {}은 비워 둔다: date={}, 시도={}, reason={}",
                            label, label, date, attempt, e.getMessage());
                    return null;
                }
                log.info("G2B {} 수집 실패, 다시 시도한다: date={}, 시도={}/{}, reason={}",
                        label, date, attempt, maxAttempts, e.getMessage());
                if (!sleep(properties.getRestrictionRetryDelay())) return null;
            }
        }
    }

    /** 기다리는 중 인터럽트되면 false (종료 중이므로 더 시도하지 않는다) */
    private static boolean sleep(Duration delay) {
        if (delay.isZero() || delay.isNegative()) return true;
        try {
            Thread.sleep(delay);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /** 같은 공고가 차수별로 여러 행 오면 가장 큰 차수. 공고는 공고번호 하나로 저장되므로 모든 행에 같은 값을 넘긴다 */
    private static Map<String, Integer> latestOrders(List<G2bNoticeItem> items) {
        Map<String, Integer> latest = new HashMap<>();
        for (G2bNoticeItem item : items) {
            latest.merge(item.bidNtceNo(), G2bNoticeMapper.parseOrder(item.bidNtceOrd()), Math::max);
        }
        return latest;
    }

    /**
     * 공고별로 그날 첨부가 있는 가장 큰 차수의 행. 최신 차수가 첨부 없이 오면(첨부 없는 변경공고) 이전 차수 행을 건너뛰더라도
     * 그 첨부를 쓸 수 있게 한다
     */
    private Map<String, G2bNoticeItem> attachmentSources(List<G2bNoticeItem> items) {
        Map<String, G2bNoticeItem> sources = new HashMap<>();
        for (G2bNoticeItem item : items) {
            if (!g2bNoticeMapper.hasAttachments(item)) continue;
            sources.merge(item.bidNtceNo(), item, (current, candidate) ->
                    G2bNoticeMapper.parseOrder(candidate.bidNtceOrd()) > G2bNoticeMapper.parseOrder(current.bidNtceOrd())
                            ? candidate : current);
        }
        return sources;
    }

    /** 조회에 성공했는데 공고 목록의 최신 차수에 행이 없으면 제한이 없는 공고다 */
    private static <T> T restrictionOf(Map<String, Map<Integer, T>> restrictions, G2bNoticeItem item,
                                       Integer latestOrder, T none) {
        if (restrictions == null) return null;
        return restrictions.getOrDefault(item.bidNtceNo(), Map.of()).getOrDefault(latestOrder, none);
    }
}
