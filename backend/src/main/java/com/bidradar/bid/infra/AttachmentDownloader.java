package com.bidradar.bid.infra;

import com.bidradar.config.AttachmentProperties;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * 첨부파일을 내려받아 저장 루트 아래에 둔다.
 * 임시 파일로 끝까지 받은 뒤 이름을 바꾸므로, 최종 경로에는 완전한 파일만 존재한다.
 */
@Component
public class AttachmentDownloader {

    private static final int BUFFER_SIZE = 8192;

    private final RestClient restClient;
    private final AttachmentProperties properties;

    public AttachmentDownloader(RestClient.Builder restClientBuilder, AttachmentProperties properties) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(properties.connectTimeout());
        requestFactory.setReadTimeout(properties.readTimeout());
        this.restClient = restClientBuilder.requestFactory(requestFactory).build();
        this.properties = properties;
    }

    /**
     * @param relativePath 저장 루트 기준 상대 경로
     * @return 저장한 파일 크기 (bytes)
     */
    public long download(String url, String relativePath) {
        URI uri = parseUri(url);
        Path target = properties.storageRoot().resolve(relativePath);
        Path temp = null;
        try {
            Files.createDirectories(target.getParent());
            temp = Files.createTempFile(target.getParent(), "download-", ".tmp");
            long size = fetch(uri, temp);
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            return size;
        } catch (IOException | RestClientException e) {
            throw new AttachmentDownloadException("첨부파일을 받거나 저장하지 못했습니다.", e);
        } finally {
            deleteQuietly(temp);
        }
    }

    public boolean exists(String relativePath) {
        return Files.isRegularFile(properties.storageRoot().resolve(relativePath));
    }

    private long fetch(URI uri, Path temp) {
        return restClient.get()
                .uri(uri)
                .exchange((request, response) -> {
                    if (!response.getStatusCode().is2xxSuccessful()) {
                        throw new AttachmentDownloadException(
                                "첨부파일 서버가 오류를 반환했습니다: HTTP " + response.getStatusCode().value());
                    }
                    return writeBody(response, temp);
                });
    }

    private long writeBody(ClientHttpResponse response, Path temp) throws IOException {
        long maxBytes = properties.maxFileSize().toBytes();
        long expected = response.getHeaders().getContentLength();
        if (expected > maxBytes) {
            throw tooLarge();
        }

        long size = 0;
        try (InputStream in = response.getBody(); OutputStream out = Files.newOutputStream(temp)) {
            byte[] buffer = new byte[BUFFER_SIZE];
            int read;
            while ((read = in.read(buffer)) != -1) {
                size += read;
                if (size > maxBytes) {
                    throw tooLarge();
                }
                out.write(buffer, 0, read);
            }
        }

        if (size == 0) {
            throw new AttachmentDownloadException("첨부파일이 비어 있습니다.");
        }
        if (expected >= 0 && size != expected) {
            throw new AttachmentDownloadException("첨부파일을 끝까지 받지 못했습니다.");
        }
        return size;
    }

    private AttachmentDownloadException tooLarge() {
        return new AttachmentDownloadException("첨부파일이 최대 크기(" + properties.maxFileSize() + ")를 넘습니다.");
    }

    private static URI parseUri(String url) {
        if (url == null || url.isBlank()) {
            throw new AttachmentDownloadException("첨부파일 주소가 없습니다.");
        }
        try {
            URI uri = URI.create(url.trim());
            if (!"https".equalsIgnoreCase(uri.getScheme()) && !"http".equalsIgnoreCase(uri.getScheme())) {
                throw new AttachmentDownloadException("첨부파일 주소가 올바르지 않습니다.");
            }
            return uri;
        } catch (IllegalArgumentException e) {
            throw new AttachmentDownloadException("첨부파일 주소가 올바르지 않습니다.", e);
        }
    }

    private static void deleteQuietly(Path temp) {
        if (temp == null) return;
        try {
            Files.deleteIfExists(temp);
        } catch (IOException ignored) {
            // 임시 파일이 남아도 최종 경로와 이름이 달라 완료된 파일로 쓰이지 않는다.
        }
    }
}
