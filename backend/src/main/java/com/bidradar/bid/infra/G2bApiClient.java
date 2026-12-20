package com.bidradar.bid.infra;

import com.bidradar.bid.infra.dto.G2bLicenseLimitItem;
import com.bidradar.bid.infra.dto.G2bNoticeItem;
import com.bidradar.bid.infra.dto.G2bRegionRestrictionItem;
import com.bidradar.config.G2bProperties;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

@Slf4j
@Component
public class G2bApiClient {

    private static final String CONSTRUCTION = "getBidPblancListInfoCnstwk";
    private static final String SERVICE = "getBidPblancListInfoServc";
    private static final String GOODS = "getBidPblancListInfoThng";
    private static final String REGION_RESTRICTION = "getBidPblancListInfoPrtcptPsblRgn";
    private static final String LICENSE_LIMIT = "getBidPblancListInfoLicenseLimit";
    private static final DateTimeFormatter DATE_PARAM_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final RestClient restClient;
    private final G2bProperties properties;
    private final ObjectMapper objectMapper;

    public G2bApiClient(RestClient.Builder restClientBuilder, G2bProperties properties, ObjectMapper objectMapper) {
        // 대기 시간을 지정하지 않으면 나라장터가 응답을 멈췄을 때 수집이 끝나지 않는다
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(properties.getConnectTimeout());
        requestFactory.setReadTimeout(properties.getReadTimeout());
        this.restClient = restClientBuilder.baseUrl(properties.getBaseUrl()).requestFactory(requestFactory).build();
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
     * 그날 등록된 참가가능지역을 모두 받는다. 제한이 있는 공고만 행이 오므로, 일부만 받은 결과를 쓰면
     * 제한 있는 공고를 "제한 없음"으로 잘못 판정한다. 실패 기준은 {@link #fetchAllStrict}.
     */
    public List<G2bRegionRestrictionItem> fetchRegionRestrictions(LocalDate date) {
        return fetchAllStrict(REGION_RESTRICTION, "참가가능지역", date, new TypeReference<>() {},
                row -> row.bidNtceNo() + "|" + row.bidNtceOrd() + "|" + row.lmtSno());
    }

    /** 그날 등록된 면허제한을 모두 받는다. 참가가능지역과 같은 이유로 일부만 받으면 실패로 본다 */
    public List<G2bLicenseLimitItem> fetchLicenseLimits(LocalDate date) {
        return fetchAllStrict(LICENSE_LIMIT, "면허제한", date, new TypeReference<>() {},
                row -> row.bidNtceNo() + "|" + row.bidNtceOrd() + "|" + row.lmtGrpNo() + "|" + row.lmtSno());
    }

    /**
     * 모든 페이지를 받는다. 한 페이지라도 실패하거나(HTTP 오류, 파싱 실패, resultCode != 00, 전체 건수 누락),
     * 전체 건수 전에 빈 페이지가 오거나, 중복을 뺀 행이 전체 건수보다 적으면 G2bApiException을 던진다.
     * 나라장터는 페이지 사이에 같은 행을 다시 주고 다른 행을 빠뜨릴 때가 있다
     * (2026-12-19 실측: 행 수는 전체 건수와 같았는데 공고 13건의 지역이 빠짐).
     */
    private <T> List<T> fetchAllStrict(String operation, String label, LocalDate date,
                                       TypeReference<List<T>> type, Function<T, String> rowKey) {
        List<T> all = new ArrayList<>();
        int pageNo = 1;
        int totalCount;

        while (true) {
            JsonNode body = fetchBodyStrict(operation, date, pageNo);
            totalCount = requireTotalCount(body, label, date, pageNo);
            JsonNode itemsNode = body.path("items");
            List<T> items = itemsNode.isArray() ? objectMapper.convertValue(itemsNode, type) : List.of();
            all.addAll(items);
            if (all.size() >= totalCount) break;
            if (items.isEmpty()) {
                throw new G2bApiException(label + " 응답이 중간에 끊김: date=" + date + ", 받은 행=" + all.size() + ", 전체=" + totalCount);
            }
            pageNo++;
        }

        Map<String, T> distinct = new LinkedHashMap<>();
        for (T row : all) {
            distinct.putIfAbsent(rowKey.apply(row), row);
        }
        if (distinct.size() < totalCount) {
            throw new G2bApiException(label + " 응답에 중복 행이 있어 일부가 빠짐: date=" + date
                    + ", 받은 행=" + all.size() + ", 중복 제외=" + distinct.size() + ", 전체=" + totalCount);
        }

        log.debug("G2B {} 수집 완료: {}건 ({})", operation, distinct.size(), date);
        return new ArrayList<>(distinct.values());
    }

    /**
     * 전체 건수를 확인할 수 없으면 실패로 본다. 0으로 읽으면 일부만 받은 결과를 성공으로 처리해
     * 제한 있는 공고를 "제한 없음"으로 저장하게 된다. 명시적인 0만 행이 없는 날로 인정한다.
     */
    private static int requireTotalCount(JsonNode body, String label, LocalDate date, int pageNo) {
        JsonNode node = body.path("totalCount");
        if (node.isIntegralNumber() && node.asInt() >= 0) {
            return node.asInt();
        }
        if (node.isTextual() && node.asText().trim().matches("\\d+")) {
            return Integer.parseInt(node.asText().trim());
        }
        throw new G2bApiException(label + " 응답에 전체 건수가 없음: date=" + date + ", page=" + pageNo);
    }

    private JsonNode fetchBodyStrict(String operation, LocalDate date, int pageNo) {
        String responseBody = get(operation, date, pageNo);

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
        return parsePageResult(get(operation, date, pageNo), operation, date);
    }

    /** HTTP 오류·연결 실패·대기 시간 초과는 G2bApiException으로 던진다 */
    private String get(String operation, LocalDate date, int pageNo) {
        try {
            return restClient.get()
                    .uri(URI.create(buildUrl(operation, date, pageNo)))
                    .retrieve()
                    .body(String.class);
        } catch (RuntimeException e) {
            // 원래 예외 메시지에는 ServiceKey가 담긴 요청 URL이 들어갈 수 있어 예외 종류만 남긴다
            throw new G2bApiException("G2B 호출 실패: operation=" + operation + ", date=" + date + ", page=" + pageNo
                    + ", error=" + errorType(e));
        }
    }

    /** 예외 종류와 원인 예외의 종류. 대기 시간 초과(SocketTimeoutException)를 로그에서 구분할 수 있다 */
    private static String errorType(RuntimeException e) {
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) root = root.getCause();
        return root == e ? e.getClass().getSimpleName()
                : e.getClass().getSimpleName() + "(" + root.getClass().getSimpleName() + ")";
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
