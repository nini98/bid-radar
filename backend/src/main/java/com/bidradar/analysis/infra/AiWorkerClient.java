package com.bidradar.analysis.infra;

import com.bidradar.config.AiWorkerProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Map;

@Slf4j
@Component
public class AiWorkerClient {

    private final RestClient restClient;

    public AiWorkerClient(RestClient.Builder restClientBuilder, AiWorkerProperties properties) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(properties.connectTimeout());
        requestFactory.setReadTimeout(properties.readTimeout());
        this.restClient = restClientBuilder
                .baseUrl(properties.baseUrl())
                .requestFactory(requestFactory)
                .build();
    }

    /**
     * 작업 번호만 넘긴다. AI Worker는 작업을 분석 중으로 바꾸고 바로 응답하며, 분석은 뒤에서 진행한다.
     *
     * @return AI Worker가 작업을 받았으면 {@code true}, 이미 대기 중이 아니라서(409) 받지 않았으면 {@code false}
     * @throws AiWorkerUnavailableException 연결 실패, 시간 초과, 그 밖의 오류 응답
     */
    public boolean requestAnalysis(Long analysisJobId) {
        try {
            restClient.post()
                    .uri("/analyze")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("jobId", analysisJobId))
                    .retrieve()
                    .toBodilessEntity();
            return true;
        } catch (HttpClientErrorException.Conflict e) {
            return false;
        } catch (RestClientException e) {
            throw new AiWorkerUnavailableException("AI Worker에 분석을 요청하지 못했습니다: analysisJobId=" + analysisJobId, e);
        }
    }
}
