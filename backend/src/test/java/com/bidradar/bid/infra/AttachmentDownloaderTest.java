package com.bidradar.bid.infra;

import com.bidradar.config.AttachmentProperties;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.http.Fault;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.util.unit.DataSize;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AttachmentDownloaderTest {

    static final int MAX_BYTES = 100;
    static final String PATH = "1/10.pdf";

    static WireMockServer server;

    @TempDir
    Path root;

    AttachmentDownloader downloader;

    @BeforeAll
    static void startServer() {
        server = new WireMockServer(wireMockConfig().dynamicPort());
        server.start();
    }

    @AfterAll
    static void stopServer() {
        server.stop();
    }

    @BeforeEach
    void setUp() {
        server.resetAll();
        downloader = new AttachmentDownloader(RestClient.builder(), new AttachmentProperties(
                root, DataSize.ofBytes(MAX_BYTES), 3, Duration.ofSeconds(1), Duration.ofSeconds(2)));
    }

    @Test
    @DisplayName("파일을 저장 루트 아래에 받고 크기를 반환한다")
    void 파일을_저장하고_크기를_반환한다() throws IOException {
        // given
        byte[] body = "첨부파일 내용".getBytes();
        respond(aResponse().withBody(body));

        // when
        long size = downloader.download(url(), PATH);

        // then
        assertThat(size).isEqualTo(body.length);
        assertThat(Files.readAllBytes(root.resolve(PATH))).isEqualTo(body);
        assertThat(storedFiles()).containsExactly(root.resolve(PATH));
    }

    @Test
    @DisplayName("서버가 오류를 반환하면 실패하고 파일을 남기지 않는다")
    void 서버_오류면_파일을_남기지_않는다() {
        // given - 나라장터는 없는 파일에 422와 JSON 본문을 돌려준다
        respond(aResponse().withStatus(422).withBody("{\"ErrorMsg\":\"파일이 존재하지 않습니다.\"}"));

        // when // then
        assertFailsWithoutFile("HTTP 422");
    }

    @Test
    @DisplayName("빈 파일이면 실패하고 파일을 남기지 않는다")
    void 빈_파일이면_파일을_남기지_않는다() {
        // given
        respond(aResponse().withBody(new byte[0]));

        // when // then
        assertFailsWithoutFile("비어 있습니다");
    }

    @Test
    @DisplayName("최대 크기를 넘으면 실패하고 파일을 남기지 않는다")
    void 최대_크기를_넘으면_파일을_남기지_않는다() {
        // given
        respond(aResponse().withHeader("Content-Length", String.valueOf(MAX_BYTES + 1))
                .withBody(new byte[MAX_BYTES + 1]));

        // when // then
        assertFailsWithoutFile("최대 크기");
    }

    @Test
    @DisplayName("크기를 알려주지 않는 응답도 최대 크기를 넘으면 실패한다")
    void 크기를_모르는_응답도_최대_크기를_지킨다() {
        // given - 청크 응답에는 Content-Length가 없다
        respond(aResponse().withBody(new byte[MAX_BYTES + 1]).withChunkedDribbleDelay(2, 10));

        // when // then
        assertFailsWithoutFile("최대 크기");
    }

    @Test
    @DisplayName("받는 도중 연결이 끊기면 실패하고 파일을 남기지 않는다")
    void 연결이_끊기면_파일을_남기지_않는다() {
        // given
        respond(aResponse().withFault(Fault.MALFORMED_RESPONSE_CHUNK));

        // when // then
        assertFailsWithoutFile("");
    }

    @Test
    @DisplayName("응답이 제한 시간을 넘으면 실패하고 파일을 남기지 않는다")
    void 응답이_늦으면_파일을_남기지_않는다() {
        // given
        respond(aResponse().withBody("늦은 응답").withFixedDelay(4000));

        // when // then
        assertFailsWithoutFile("");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "주소 아님", "file:///etc/hostname"})
    @DisplayName("주소가 없거나 올바르지 않으면 실패한다")
    void 주소가_올바르지_않으면_실패한다(String invalidUrl) {
        // when // then
        assertThatThrownBy(() -> downloader.download(invalidUrl, PATH))
                .isInstanceOf(AttachmentDownloadException.class);
    }

    private void respond(ResponseDefinitionBuilder response) {
        server.stubFor(get(anyUrl()).willReturn(response));
    }

    private String url() {
        return "http://localhost:" + server.port() + "/downloadFile.do?fileSeq=1";
    }

    private void assertFailsWithoutFile(String message) {
        assertThatThrownBy(() -> downloader.download(url(), PATH))
                .isInstanceOf(AttachmentDownloadException.class)
                .hasMessageContaining(message);
        assertThat(storedFiles()).isEmpty();
    }

    private List<Path> storedFiles() {
        try (Stream<Path> files = Files.walk(root)) {
            return files.filter(Files::isRegularFile).toList();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
