package com.bidradar.analysis.infra;

import com.bidradar.config.AiWorkerProperties;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.http.Fault;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.client.RestClient;

import java.time.Duration;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AiWorkerClientTest {

    // 테스트마다 새 포트로 띄운다. 시간 초과 테스트의 늦은 응답이 재사용된 연결로 다음 테스트에 섞이지 않게 하기 위해서다.
    WireMockServer server;

    AiWorkerClient client;

    @BeforeEach
    void setUp() {
        server = new WireMockServer(wireMockConfig().dynamicPort());
        server.start();
        client = clientFor(server.baseUrl(), Duration.ofSeconds(10));
    }

    @AfterEach
    void tearDown() {
        server.stop();
    }

    @Test
    @DisplayName("작업 번호만 담아 분석을 요청하고, 받았다는 응답이면 true를 돌려준다")
    void 작업_번호만_담아_요청한다() {
        // given
        server.stubFor(post("/analyze").willReturn(aResponse().withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"header\":{\"resultCode\":\"200\",\"resultMessage\":\"성공\"},\"data\":null}")));

        // when
        boolean accepted = client.requestAnalysis(42L);

        // then
        assertThat(accepted).isTrue();
        server.verify(postRequestedFor(urlEqualTo("/analyze")).withRequestBody(equalToJson("{\"jobId\": 42}")));
    }

    @Test
    @DisplayName("이미 대기 중이 아닌 작업이라는 409 응답이면 false를 돌려준다")
    void 대기_중이_아니면_false() {
        // given
        server.stubFor(post("/analyze").willReturn(aResponse().withStatus(409)));

        // when // then
        assertThat(client.requestAnalysis(42L)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(ints = {404, 422, 500, 503})
    @DisplayName("그 밖의 오류 응답은 AI Worker에 맡기지 못한 것으로 본다")
    void 오류_응답은_맡기지_못한_것이다(int status) {
        // given
        server.stubFor(post("/analyze").willReturn(aResponse().withStatus(status)));

        // when // then
        assertThatThrownBy(() -> client.requestAnalysis(42L)).isInstanceOf(AiWorkerUnavailableException.class);
    }

    @Test
    @DisplayName("응답이 제한 시간 안에 오지 않으면 맡기지 못한 것으로 본다")
    void 시간_초과는_맡기지_못한_것이다() {
        // given
        server.stubFor(post("/analyze").willReturn(aResponse().withStatus(200).withFixedDelay(2000)));
        AiWorkerClient impatient = clientFor(server.baseUrl(), Duration.ofMillis(500));

        // when // then
        assertThatThrownBy(() -> impatient.requestAnalysis(42L)).isInstanceOf(AiWorkerUnavailableException.class);
    }

    @Test
    @DisplayName("연결이 끊기면 맡기지 못한 것으로 본다")
    void 연결이_끊기면_맡기지_못한_것이다() {
        // given
        server.stubFor(post("/analyze").willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));

        // when // then
        assertThatThrownBy(() -> client.requestAnalysis(42L)).isInstanceOf(AiWorkerUnavailableException.class);
    }

    @Test
    @DisplayName("AI Worker가 꺼져 있으면 맡기지 못한 것으로 본다")
    void 꺼져_있으면_맡기지_못한_것이다() {
        // given
        int port = server.port();
        server.stop();

        // when // then
        assertThatThrownBy(() -> clientFor("http://localhost:" + port, Duration.ofSeconds(10)).requestAnalysis(42L))
                .isInstanceOf(AiWorkerUnavailableException.class);
    }

    private static AiWorkerClient clientFor(String baseUrl, Duration readTimeout) {
        return new AiWorkerClient(RestClient.builder(),
                new AiWorkerProperties(baseUrl, Duration.ofSeconds(2), readTimeout));
    }
}
