package com.bidradar.bid.infra;

import com.bidradar.bid.infra.dto.G2bLicenseLimitItem;
import com.bidradar.bid.infra.dto.G2bNoticeItem;
import com.bidradar.bid.infra.dto.G2bRegionRestrictionItem;
import com.bidradar.config.G2bProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Spring Context 없이 실행 — WireMock이 로컬 HTTP 서버 역할을 한다.
// G2bApiClient가 실제로 HTTP 요청을 보내고 응답을 파싱하는 과정을 검증한다.
class G2bApiClientTest {

    static WireMockServer wireMockServer;

    G2bApiClient client;
    final LocalDate TEST_DATE = LocalDate.of(2025, 6, 17);

    @BeforeAll
    static void startServer() {
        wireMockServer = new WireMockServer(wireMockConfig().dynamicPort());
        wireMockServer.start();
    }

    @AfterAll
    static void stopServer() {
        wireMockServer.stop();
    }

    @BeforeEach
    void setUp() {
        wireMockServer.resetAll();

        G2bProperties properties = new G2bProperties();
        properties.setBaseUrl("http://localhost:" + wireMockServer.port() + "/");
        properties.setServiceKey("testkey");
        properties.setPageSize(10);

        client = new G2bApiClient(RestClient.builder(), properties, new ObjectMapper());
    }

    @Test
    @DisplayName("공사 공고 응답을 파싱해서 G2bNoticeItem 목록을 반환한다")
    void 공사_공고_응답_파싱() {
        // given
        wireMockServer.stubFor(get(urlPathMatching(".*getBidPblancListInfoCnstwk.*"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody(singleItemResponse("20250001", "서울 도로 공사"))));

        // when
        List<G2bNoticeItem> items = client.fetchConstructionNotices(TEST_DATE);

        // then
        assertThat(items).hasSize(1);
        assertThat(items.get(0).bidNtceNo()).isEqualTo("20250001");
        assertThat(items.get(0).bidNtceNm()).isEqualTo("서울 도로 공사");
    }

    @Test
    @DisplayName("API 오류 응답(resultCode != 00)이면 빈 목록을 반환한다")
    void API_오류_응답이면_빈_목록_반환() {
        // given
        wireMockServer.stubFor(get(urlPathMatching(".*getBidPblancListInfoCnstwk.*"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody(errorResponse("99", "SERVICE ERROR"))));

        // when
        List<G2bNoticeItem> items = client.fetchConstructionNotices(TEST_DATE);

        // then
        assertThat(items).isEmpty();
    }

    @Test
    @DisplayName("totalCount가 0이면 빈 목록을 반환한다")
    void totalCount가_0이면_빈_목록_반환() {
        // given
        wireMockServer.stubFor(get(urlPathMatching(".*getBidPblancListInfoCnstwk.*"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody(emptyResponse())));

        // when
        List<G2bNoticeItem> items = client.fetchConstructionNotices(TEST_DATE);

        // then
        assertThat(items).isEmpty();
    }

    @Test
    @DisplayName("items 노드가 없으면 빈 목록을 반환한다")
    void items_노드가_없으면_빈_목록_반환() {
        // given
        wireMockServer.stubFor(get(urlPathMatching(".*getBidPblancListInfoCnstwk.*"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody(noItemsNodeResponse())));

        // when
        List<G2bNoticeItem> items = client.fetchConstructionNotices(TEST_DATE);

        // then
        assertThat(items).isEmpty();
    }

    @Test
    @DisplayName("응답 JSON이 깨진 경우 빈 목록을 반환한다")
    void 응답_JSON이_깨진_경우_빈_목록_반환() {
        // given
        wireMockServer.stubFor(get(urlPathMatching(".*getBidPblancListInfoCnstwk.*"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody("not a valid json {")));

        // when
        List<G2bNoticeItem> items = client.fetchConstructionNotices(TEST_DATE);

        // then
        assertThat(items).isEmpty();
    }

    @Test
    @DisplayName("총 건수보다 첫 페이지 결과가 적으면 다음 페이지를 이어서 호출한다")
    void 페이지네이션_다음_페이지_호출() {
        // given
        wireMockServer.stubFor(get(urlPathMatching(".*getBidPblancListInfoCnstwk.*"))
                .withQueryParam("pageNo", equalTo("1"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody(pagedResponse("20250001", "1페이지 공고", 2))));

        wireMockServer.stubFor(get(urlPathMatching(".*getBidPblancListInfoCnstwk.*"))
                .withQueryParam("pageNo", equalTo("2"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody(pagedResponse("20250002", "2페이지 공고", 2))));

        // when
        List<G2bNoticeItem> items = client.fetchConstructionNotices(TEST_DATE);

        // then
        assertThat(items).hasSize(2);
        assertThat(items.get(0).bidNtceNo()).isEqualTo("20250001");
        assertThat(items.get(1).bidNtceNo()).isEqualTo("20250002");
    }

    @Test
    @DisplayName("참가가능지역을 여러 페이지에 걸쳐 모두 받는다")
    void 참가가능지역_여러페이지_수집() {
        // given: 전체 3행, 페이지 크기 2
        G2bProperties properties = new G2bProperties();
        properties.setBaseUrl("http://localhost:" + wireMockServer.port() + "/");
        properties.setServiceKey("testkey");
        properties.setPageSize(2);
        G2bApiClient pagedClient = new G2bApiClient(RestClient.builder(), properties, new ObjectMapper());
        wireMockServer.stubFor(get(urlPathMatching(".*getBidPblancListInfoPrtcptPsblRgn.*"))
                .withQueryParam("pageNo", equalTo("1"))
                .willReturn(okJson(regionResponse(3, "R1|000|1|부산광역시", "R2|000|1|경기도 수원시"))));
        wireMockServer.stubFor(get(urlPathMatching(".*getBidPblancListInfoPrtcptPsblRgn.*"))
                .withQueryParam("pageNo", equalTo("2"))
                .willReturn(okJson(regionResponse(3, "R2|000|2|경기도 화성시"))));

        // when
        List<G2bRegionRestrictionItem> rows = pagedClient.fetchRegionRestrictions(TEST_DATE);

        // then
        assertThat(rows).extracting(G2bRegionRestrictionItem::prtcptPsblRgnNm)
                .containsExactly("부산광역시", "경기도 수원시", "경기도 화성시");
    }

    @Test
    @DisplayName("참가가능지역이 하나도 없는 날은 빈 목록을 반환한다")
    void 참가가능지역_없는날은_빈목록() {
        // given
        wireMockServer.stubFor(get(urlPathMatching(".*getBidPblancListInfoPrtcptPsblRgn.*"))
                .willReturn(okJson(regionResponse(0))));

        // when
        List<G2bRegionRestrictionItem> rows = client.fetchRegionRestrictions(TEST_DATE);

        // then
        assertThat(rows).isEmpty();
    }

    @Test
    @DisplayName("참가가능지역 조회가 오류 코드를 돌려주면 일부 결과를 쓰지 않도록 예외를 던진다")
    void 참가가능지역_오류응답이면_예외() {
        // given
        wireMockServer.stubFor(get(urlPathMatching(".*getBidPblancListInfoPrtcptPsblRgn.*"))
                .willReturn(okJson(errorResponse("22", "LIMITED NUMBER OF SERVICE REQUESTS EXCEEDS ERROR"))));

        // when, then
        assertThatThrownBy(() -> client.fetchRegionRestrictions(TEST_DATE))
                .isInstanceOf(G2bApiException.class)
                .hasMessageContaining("22");
    }

    @Test
    @DisplayName("참가가능지역 두 번째 페이지가 실패하면 예외를 던지고, 메시지에 서비스 키를 담지 않는다")
    void 참가가능지역_중간페이지_실패면_예외() {
        // given
        G2bProperties properties = new G2bProperties();
        properties.setBaseUrl("http://localhost:" + wireMockServer.port() + "/");
        properties.setServiceKey("testkey");
        properties.setPageSize(1);
        G2bApiClient pagedClient = new G2bApiClient(RestClient.builder(), properties, new ObjectMapper());
        wireMockServer.stubFor(get(urlPathMatching(".*getBidPblancListInfoPrtcptPsblRgn.*"))
                .withQueryParam("pageNo", equalTo("1"))
                .willReturn(okJson(regionResponse(2, "R1|000|1|부산광역시"))));
        wireMockServer.stubFor(get(urlPathMatching(".*getBidPblancListInfoPrtcptPsblRgn.*"))
                .withQueryParam("pageNo", equalTo("2"))
                .willReturn(serverError()));

        // when, then
        assertThatThrownBy(() -> pagedClient.fetchRegionRestrictions(TEST_DATE))
                .isInstanceOf(G2bApiException.class)
                .hasNoCause()
                .message().doesNotContain("testkey");
    }

    @Test
    @DisplayName("참가가능지역 페이지 사이에 같은 행이 다시 와서 다른 행이 빠지면 예외를 던진다")
    void 참가가능지역_중복행으로_일부가_빠지면_예외() {
        // given: 전체 2행인데 두 페이지 모두 R1 행을 줘서 R2 행이 빠졌다
        G2bProperties properties = new G2bProperties();
        properties.setBaseUrl("http://localhost:" + wireMockServer.port() + "/");
        properties.setServiceKey("testkey");
        properties.setPageSize(1);
        G2bApiClient pagedClient = new G2bApiClient(RestClient.builder(), properties, new ObjectMapper());
        wireMockServer.stubFor(get(urlPathMatching(".*getBidPblancListInfoPrtcptPsblRgn.*"))
                .willReturn(okJson(regionResponse(2, "R1|000|1|부산광역시"))));

        // when, then
        assertThatThrownBy(() -> pagedClient.fetchRegionRestrictions(TEST_DATE))
                .isInstanceOf(G2bApiException.class)
                .hasMessageContaining("중복");
    }

    @Test
    @DisplayName("참가가능지역 응답에 전체 건수가 없으면 받은 행을 성공으로 쓰지 않고 예외를 던진다")
    void 참가가능지역_전체건수_누락이면_예외() {
        // given
        wireMockServer.stubFor(get(urlPathMatching(".*getBidPblancListInfoPrtcptPsblRgn.*"))
                .willReturn(okJson("""
                        {"response":{"header":{"resultCode":"00","resultMsg":"정상"},
                         "body":{"items":[{"bidNtceNo":"R1","bidNtceOrd":"000","lmtSno":"1","prtcptPsblRgnNm":"부산광역시"}],"numOfRows":10,"pageNo":1}}}
                        """)));

        // when, then
        assertThatThrownBy(() -> client.fetchRegionRestrictions(TEST_DATE))
                .isInstanceOf(G2bApiException.class)
                .hasMessageContaining("전체 건수");
    }

    @Test
    @DisplayName("참가가능지역 응답에 body가 없으면 예외를 던진다")
    void 참가가능지역_body_누락이면_예외() {
        // given
        wireMockServer.stubFor(get(urlPathMatching(".*getBidPblancListInfoPrtcptPsblRgn.*"))
                .willReturn(okJson("""
                        {"response":{"header":{"resultCode":"00","resultMsg":"정상"}}}
                        """)));

        // when, then
        assertThatThrownBy(() -> client.fetchRegionRestrictions(TEST_DATE))
                .isInstanceOf(G2bApiException.class);
    }

    @Test
    @DisplayName("참가가능지역 전체 건수가 숫자가 아니면 예외를 던진다")
    void 참가가능지역_전체건수가_숫자가_아니면_예외() {
        // given
        wireMockServer.stubFor(get(urlPathMatching(".*getBidPblancListInfoPrtcptPsblRgn.*"))
                .willReturn(okJson("""
                        {"response":{"header":{"resultCode":"00","resultMsg":"정상"},
                         "body":{"items":[],"numOfRows":10,"pageNo":1,"totalCount":"abc"}}}
                        """)));

        // when, then
        assertThatThrownBy(() -> client.fetchRegionRestrictions(TEST_DATE))
                .isInstanceOf(G2bApiException.class);
    }

    @Test
    @DisplayName("면허제한을 여러 페이지에 걸쳐 모두 받는다")
    void 면허제한_여러페이지_수집() {
        // given
        G2bApiClient pagedClient = pagedClient();
        wireMockServer.stubFor(get(urlPathMatching(".*getBidPblancListInfoLicenseLimit.*"))
                .withQueryParam("pageNo", equalTo("1"))
                .willReturn(okJson(licenseResponse(2, "R1|000|1|1|전기공사업/0037"))));
        wireMockServer.stubFor(get(urlPathMatching(".*getBidPblancListInfoLicenseLimit.*"))
                .withQueryParam("pageNo", equalTo("2"))
                .willReturn(okJson(licenseResponse(2, "R1|000|2|2|정보통신공사업/0036"))));

        // when
        List<G2bLicenseLimitItem> rows = pagedClient.fetchLicenseLimits(TEST_DATE);

        // then
        assertThat(rows).extracting(G2bLicenseLimitItem::lcnsLmtNm)
                .containsExactly("전기공사업/0037", "정보통신공사업/0036");
    }

    @Test
    @DisplayName("면허제한 두 번째 페이지가 실패하면 예외를 던지고, 메시지에 서비스 키를 담지 않는다")
    void 면허제한_중간페이지_실패면_예외() {
        // given
        G2bApiClient pagedClient = pagedClient();
        wireMockServer.stubFor(get(urlPathMatching(".*getBidPblancListInfoLicenseLimit.*"))
                .withQueryParam("pageNo", equalTo("1"))
                .willReturn(okJson(licenseResponse(2, "R1|000|1|1|전기공사업/0037"))));
        wireMockServer.stubFor(get(urlPathMatching(".*getBidPblancListInfoLicenseLimit.*"))
                .withQueryParam("pageNo", equalTo("2"))
                .willReturn(serverError()));

        // when, then
        assertThatThrownBy(() -> pagedClient.fetchLicenseLimits(TEST_DATE))
                .isInstanceOf(G2bApiException.class)
                .hasNoCause()
                .message().doesNotContain("testkey");
    }

    @Test
    @DisplayName("면허제한 페이지 사이에 같은 행이 다시 와서 다른 행이 빠지면 예외를 던진다")
    void 면허제한_중복행으로_일부가_빠지면_예외() {
        // given
        G2bApiClient pagedClient = pagedClient();
        wireMockServer.stubFor(get(urlPathMatching(".*getBidPblancListInfoLicenseLimit.*"))
                .willReturn(okJson(licenseResponse(2, "R1|000|1|1|전기공사업/0037"))));

        // when, then
        assertThatThrownBy(() -> pagedClient.fetchLicenseLimits(TEST_DATE))
                .isInstanceOf(G2bApiException.class)
                .hasMessageContaining("면허제한")
                .hasMessageContaining("중복");
    }

    @Test
    @DisplayName("같은 공고·차수에서 그룹이 달라도 순번이 같으면 다른 행으로 본다")
    void 면허제한_그룹이_다르면_다른행() {
        // given
        wireMockServer.stubFor(get(urlPathMatching(".*getBidPblancListInfoLicenseLimit.*"))
                .willReturn(okJson(licenseResponse(2, "R1|000|1|1|전기공사업/0037", "R1|000|2|1|정보통신공사업/0036"))));

        // when
        List<G2bLicenseLimitItem> rows = client.fetchLicenseLimits(TEST_DATE);

        // then
        assertThat(rows).hasSize(2);
    }

    @Test
    @DisplayName("한 번에 받는 행 수 설정값을 요청의 numOfRows로 보낸다")
    void 행_수_설정값을_요청에_반영() {
        // given
        wireMockServer.stubFor(get(urlPathMatching(".*getBidPblancListInfoServc.*"))
                .willReturn(okJson(singleItemResponse("20250001", "용역"))));

        // when
        client.fetchServiceNotices(TEST_DATE);

        // then
        wireMockServer.verify(getRequestedFor(urlPathMatching(".*getBidPblancListInfoServc.*"))
                .withQueryParam("numOfRows", equalTo("10")));
    }

    @Test
    @DisplayName("공고 목록 조회가 HTTP 오류로 실패하면 예외를 던지고, 메시지에 서비스 키를 담지 않는다")
    void 공고_목록_HTTP_오류면_서비스키_없는_예외() {
        // given
        wireMockServer.stubFor(get(urlPathMatching(".*getBidPblancListInfoServc.*"))
                .willReturn(aResponse().withStatus(500)));

        // when, then
        assertThatThrownBy(() -> client.fetchServiceNotices(TEST_DATE))
                .isInstanceOf(G2bApiException.class)
                .hasNoCause()
                .message().doesNotContain("testkey");
    }

    @Test
    @DisplayName("나라장터가 응답을 멈추면 응답 대기 시간이 지난 뒤 서비스 키 없는 예외로 끝난다")
    void 응답이_멈추면_대기_시간_안에_실패() {
        // given
        wireMockServer.stubFor(get(urlPathMatching(".*getBidPblancListInfoServc.*"))
                .willReturn(okJson(singleItemResponse("20250001", "용역")).withFixedDelay(5_000)));
        G2bProperties properties = new G2bProperties();
        properties.setBaseUrl("http://localhost:" + wireMockServer.port() + "/");
        properties.setServiceKey("testkey");
        properties.setReadTimeout(Duration.ofMillis(300));
        G2bApiClient timeoutClient = new G2bApiClient(RestClient.builder(), properties, new ObjectMapper());

        // when
        long startedAt = System.nanoTime();
        Throwable thrown = org.assertj.core.api.Assertions.catchThrowable(() -> timeoutClient.fetchServiceNotices(TEST_DATE));
        Duration elapsed = Duration.ofNanos(System.nanoTime() - startedAt);

        // then
        assertThat(thrown).isInstanceOf(G2bApiException.class)
                .hasMessageContaining("SocketTimeoutException")
                .message().doesNotContain("testkey");
        assertThat(elapsed).isLessThan(Duration.ofSeconds(3));
    }

    @Test
    @DisplayName("참가가능지역 조회도 응답이 멈추면 대기 시간이 지난 뒤 예외로 끝난다")
    void 참가가능지역_응답이_멈추면_실패() {
        // given
        wireMockServer.stubFor(get(urlPathMatching(".*getBidPblancListInfoPrtcptPsblRgn.*"))
                .willReturn(okJson(regionResponse(0)).withFixedDelay(5_000)));
        G2bProperties properties = new G2bProperties();
        properties.setBaseUrl("http://localhost:" + wireMockServer.port() + "/");
        properties.setServiceKey("testkey");
        properties.setReadTimeout(Duration.ofMillis(300));
        G2bApiClient timeoutClient = new G2bApiClient(RestClient.builder(), properties, new ObjectMapper());

        // when, then
        assertThatThrownBy(() -> timeoutClient.fetchRegionRestrictions(TEST_DATE))
                .isInstanceOf(G2bApiException.class)
                .hasMessageContaining("SocketTimeoutException");
    }

    private G2bApiClient pagedClient() {
        G2bProperties properties = new G2bProperties();
        properties.setBaseUrl("http://localhost:" + wireMockServer.port() + "/");
        properties.setServiceKey("testkey");
        properties.setPageSize(1);
        return new G2bApiClient(RestClient.builder(), properties, new ObjectMapper());
    }

    /** row 형식: "공고번호|차수|제한그룹|제한순번|면허명/코드" */
    private String licenseResponse(int totalCount, String... rows) {
        String items = java.util.Arrays.stream(rows).map(row -> {
            String[] f = row.split("\\|");
            return """
                    {"bidNtceNo":"%s","bidNtceOrd":"%s","lmtGrpNo":"%s","lmtSno":"%s","lcnsLmtNm":"%s","permsnIndstrytyList":"","indstrytyMfrcFldList":"","rgstDt":"2025-06-17 09:00:00","bsnsDivNm":"공사"}"""
                    .formatted(f[0], f[1], f[2], f[3], f[4]);
        }).collect(java.util.stream.Collectors.joining(","));
        return """
                {"response":{"header":{"resultCode":"00","resultMsg":"정상"},
                 "body":{"items":[%s],"numOfRows":10,"pageNo":1,"totalCount":%d}}}
                """.formatted(items, totalCount);
    }

    /** row 형식: "공고번호|차수|제한순번|지역명" */
    private String regionResponse(int totalCount, String... rows) {
        String items = java.util.Arrays.stream(rows).map(row -> {
            String[] f = row.split("\\|");
            return """
                    {"bidNtceNo":"%s","bidNtceOrd":"%s","lmtSno":"%s","prtcptPsblRgnNm":"%s","rgstDt":"2025-06-17 09:00:00","bsnsDivNm":"용역"}"""
                    .formatted(f[0], f[1], f[2], f[3]);
        }).collect(java.util.stream.Collectors.joining(","));
        return """
                {"response":{"header":{"resultCode":"00","resultMsg":"정상"},
                 "body":{"items":[%s],"numOfRows":10,"pageNo":1,"totalCount":%d}}}
                """.formatted(items, totalCount);
    }

    private String singleItemResponse(String bidNtceNo, String bidNtceNm) {
        return """
                {
                  "response": {
                    "header": { "resultCode": "00", "resultMsg": "OK" },
                    "body": {
                      "totalCount": 1,
                      "items": [
                        {
                          "bidNtceNo": "%s",
                          "bidNtceOrd": "00",
                          "bidNtceNm": "%s",
                          "ntceInsttNm": "테스트기관",
                          "bidMethdNm": "전자입찰",
                          "bidNtceDt": "2025-06-17 09:00:00",
                          "bidClseDt": "2025-06-20 18:00:00"
                        }
                      ]
                    }
                  }
                }
                """.formatted(bidNtceNo, bidNtceNm);
    }

    private String pagedResponse(String bidNtceNo, String bidNtceNm, int totalCount) {
        return """
                {
                  "response": {
                    "header": { "resultCode": "00", "resultMsg": "OK" },
                    "body": {
                      "totalCount": %d,
                      "items": [
                        {
                          "bidNtceNo": "%s",
                          "bidNtceOrd": "00",
                          "bidNtceNm": "%s",
                          "bidNtceDt": "2025-06-17 09:00:00"
                        }
                      ]
                    }
                  }
                }
                """.formatted(totalCount, bidNtceNo, bidNtceNm);
    }

    private String errorResponse(String code, String msg) {
        return """
                {
                  "response": {
                    "header": { "resultCode": "%s", "resultMsg": "%s" },
                    "body": {}
                  }
                }
                """.formatted(code, msg);
    }

    private String emptyResponse() {
        return """
                {
                  "response": {
                    "header": { "resultCode": "00", "resultMsg": "OK" },
                    "body": { "totalCount": 0 }
                  }
                }
                """;
    }

    private String noItemsNodeResponse() {
        return """
                {
                  "response": {
                    "header": { "resultCode": "00", "resultMsg": "OK" },
                    "body": { "totalCount": 1 }
                  }
                }
                """;
    }
}
