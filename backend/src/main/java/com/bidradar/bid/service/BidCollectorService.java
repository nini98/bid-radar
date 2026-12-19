package com.bidradar.bid.service;

import com.bidradar.bid.infra.G2bApiClient;
import com.bidradar.bid.infra.dto.G2bNoticeItem;
import com.bidradar.bid.service.BidNoticeProcessor.ProcessResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class BidCollectorService {

    private final G2bApiClient g2bApiClient;
    private final BidNoticeProcessor processor;
    private final G2bNoticeMapper g2bNoticeMapper;

    public void collect(LocalDate date) {
        List<G2bNoticeItem> items = new ArrayList<>();
        items.addAll(g2bApiClient.fetchConstructionNotices(date));
        items.addAll(g2bApiClient.fetchServiceNotices(date));
        items.addAll(g2bApiClient.fetchGoodsNotices(date));

        // 목록을 받은 뒤에 조회한다. 참가가능지역은 공고와 함께 등록되므로, 목록에 있는 공고의 지역은 이미 조회된다
        Map<String, Map<Integer, String>> regionRestrictions = fetchRegionRestrictions(date);
        Map<String, Integer> latestOrders = latestOrders(items);

        Map<ProcessResult, Integer> counts = new EnumMap<>(ProcessResult.class);
        int failed = 0;
        for (G2bNoticeItem item : items) {
            try {
                ProcessResult result = processor.process(item, regionRestrictionOf(regionRestrictions, latestOrders, item));
                counts.merge(result, 1, Integer::sum);
            } catch (Exception e) {
                failed++;
                log.error("공고 저장 실패: bidNtceNo={}", item.bidNtceNo(), e);
            }
        }

        log.info("G2B 공고 수집 완료: date={}, 신규저장={}, 지역제한갱신={}, 변화없음={}, 실패={}, 지역제한수집={}",
                date, counts.getOrDefault(ProcessResult.SAVED, 0), counts.getOrDefault(ProcessResult.UPDATED, 0),
                counts.getOrDefault(ProcessResult.SKIPPED, 0), failed, regionRestrictions != null ? "성공" : "실패");
    }

    /** 받지 못하면 null. 그날 공고는 모두 "지역 제한 정보 없음(채점 제외)"이 된다 */
    private Map<String, Map<Integer, String>> fetchRegionRestrictions(LocalDate date) {
        try {
            return g2bNoticeMapper.toRegionRestrictions(g2bApiClient.fetchRegionRestrictions(date));
        } catch (Exception e) {
            log.warn("G2B 참가가능지역 수집 실패, 이번 수집의 지역 제한은 비워 둔다: date={}, reason={}", date, e.getMessage());
            return null;
        }
    }

    /** 같은 공고가 차수별로 여러 행 오면 가장 큰 차수. 공고는 공고번호 하나로 저장되므로 모든 행에 같은 지역 제한을 넘긴다 */
    private static Map<String, Integer> latestOrders(List<G2bNoticeItem> items) {
        Map<String, Integer> latest = new HashMap<>();
        for (G2bNoticeItem item : items) {
            latest.merge(item.bidNtceNo(), G2bNoticeMapper.parseOrder(item.bidNtceOrd()), Math::max);
        }
        return latest;
    }

    /** 조회에 성공했는데 공고 목록의 최신 차수에 지역 행이 없으면 지역 제한이 없는 공고다 */
    private static String regionRestrictionOf(Map<String, Map<Integer, String>> regionRestrictions,
                                              Map<String, Integer> latestOrders, G2bNoticeItem item) {
        if (regionRestrictions == null) return null;
        return regionRestrictions.getOrDefault(item.bidNtceNo(), Map.of())
                .getOrDefault(latestOrders.get(item.bidNtceNo()), "");
    }
}
