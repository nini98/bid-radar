package com.bidradar.bid.infra;

import com.bidradar.bid.infra.dto.G2bNoticeItem;
import com.bidradar.bid.infra.dto.G2bRegionRestrictionItem;
import com.bidradar.config.G2bProperties;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Slf4j
@Component
public class G2bApiClient {

    private static final String CONSTRUCTION = "getBidPblancListInfoCnstwk";
    private static final String SERVICE = "getBidPblancListInfoServc";
    private static final String GOODS = "getBidPblancListInfoThng";
    private static final String REGION_RESTRICTION = "getBidPblancListInfoPrtcptPsblRgn";
    private static final DateTimeFormatter DATE_PARAM_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final RestClient restClient;
    private final G2bProperties properties;
    private final ObjectMapper objectMapper;

    public G2bApiClient(RestClient.Builder restClientBuilder, G2bProperties properties, ObjectMapper objectMapper) {
        this.restClient = restClientBuilder.baseUrl(properties.getBaseUrl()).build();
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    public List<G2bNoticeItem> fetchConstructionNotices(LocalDate date) {
        return fetchAll(CONSTRUCTION, date);
    }

    public List<G2bNoticeItem> fetchServiceNotices(LocalDate date) {
        return fetchAll(SERVICE, date);
    }

    public List<G2bNoticeItem> fetchGoodsNotices(LocalDate date) {
        return fetchAll(GOODS, date);
    }

    /**
     * 그날 등록된 참가가능지역을 모두 받는다. 제한이 있는 공고만 행이 오므로, 일부 페이지만 받은 결과를 쓰면
     * 제한 있는 공고를 "제한 없음"으로 잘못 판정한다. 그래서 한 페이지라도 실패하면 G2bApiException을 던진다.
     */
    public List<G2bRegionRestrictionItem> fetchRegionRestrictions(LocalDate date) {
        List<G2bRegionRestrictionItem> all = new ArrayList<>();
        int pageNo = 1;

        while (true) {
            JsonNode body = fetchBodyStrict(REGION_RESTRICTION, date, pageNo);
            int totalCount = body.path("totalCount").asInt(0);
            JsonNode itemsNode = body.path("items");
            List<G2bRegionRestrictionItem> items = itemsNode.isArray()
                    ? objectMapper.convertValue(itemsNode, new TypeReference<>() {})
                    : List.of();
            all.addAll(items);
            if (all.size() >= totalCount) break;
            if (items.isEmpty()) {
                throw new G2bApiException("참가가능지역 응답이 중간에 끊김: date=" + date + ", 받은 행=" + all.size() + ", 전체=" + totalCount);
            }
            pageNo++;
        }

        log.debug("G2B {} 수집 완료: {}건 ({})", REGION_RESTRICTION, all.size(), date);
        return all;
    }

    private JsonNode fetchBodyStrict(String operation, LocalDate date, int pageNo) {
        String responseBody;
        try {
            responseBody = restClient.get()
                    .uri(URI.create(buildUrl(operation, date, pageNo)))
                    .retrieve()
                    .body(String.class);
        } catch (RuntimeException e) {
            // 원래 예외 메시지에는 ServiceKey가 담긴 요청 URL이 들어갈 수 있어 예외 종류만 남긴다
            throw new G2bApiException("G2B 호출 실패: operation=" + operation + ", date=" + date + ", page=" + pageNo
                    + ", error=" + e.getClass().getSimpleName());
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(responseBody);
        } catch (Exception e) {
            throw new G2bApiException("G2B 응답 파싱 실패: operation=" + operation + ", date=" + date + ", page=" + pageNo, e);
        }
        JsonNode header = root.path("response").path("header");
        String resultCode = header.path("resultCode").asText();
        if (!"00".equals(resultCode)) {
            throw new G2bApiException("G2B 오류 응답: operation=" + operation + ", date=" + date + ", page=" + pageNo
                    + ", code=" + resultCode + ", msg=" + header.path("resultMsg").asText());
        }
        return root.path("response").path("body");
    }

    private List<G2bNoticeItem> fetchAll(String operation, LocalDate date) {
        List<G2bNoticeItem> all = new ArrayList<>();
        int pageNo = 1;

        while (true) {
            PageResult result = fetchPage(operation, date, pageNo);
            all.addAll(result.items());
            if (all.size() >= result.totalCount() || result.items().isEmpty()) break;
            pageNo++;
        }

        log.debug("G2B {} 수집 완료: {}건 ({})", operation, all.size(), date);
        return all;
    }

    private PageResult fetchPage(String operation, LocalDate date, int pageNo) {
        String url = buildUrl(operation, date, pageNo);

        String responseBody = restClient.get()
                .uri(URI.create(url))
                .retrieve()
                .body(String.class);

        return parsePageResult(responseBody, operation, date);
    }

    private String buildUrl(String operation, LocalDate date, int pageNo) {
        String dateStr = date.format(DATE_PARAM_FORMAT);
        return properties.getBaseUrl() + operation
                + "?ServiceKey=" + properties.getServiceKey()
                + "&type=json"
                + "&numOfRows=" + properties.getPageSize()
                + "&pageNo=" + pageNo
                + "&inqryDiv=1"
                + "&inqryBgnDt=" + dateStr + "0000"
                + "&inqryEndDt=" + dateStr + "2359";
    }

    private PageResult parsePageResult(String responseBody, String operation, LocalDate date) {
        try {
            JsonNode root = objectMapper.readTree(responseBody);
            JsonNode header = root.path("response").path("header");
            String resultCode = header.path("resultCode").asText();
            if (!"00".equals(resultCode)) {
                log.warn("G2B API 오류 응답: operation={}, date={}, code={}, msg={}",
                        operation, date, resultCode, header.path("resultMsg").asText());
                return new PageResult(Collections.emptyList(), 0);
            }

            JsonNode body = root.path("response").path("body");
            int totalCount = body.path("totalCount").asInt(0);
            if (totalCount == 0) return new PageResult(Collections.emptyList(), 0);

            JsonNode itemsNode = body.path("items");
            if (itemsNode.isMissingNode() || itemsNode.isNull() || !itemsNode.isArray()) {
                return new PageResult(Collections.emptyList(), totalCount);
            }

            List<G2bNoticeItem> items = objectMapper.convertValue(itemsNode, new TypeReference<>() {});
            return new PageResult(items, totalCount);

        } catch (Exception e) {
            log.error("G2B API 응답 파싱 실패: operation={}, date={}", operation, date, e);
            return new PageResult(Collections.emptyList(), 0);
        }
    }

    private record PageResult(List<G2bNoticeItem> items, int totalCount) {}
}
