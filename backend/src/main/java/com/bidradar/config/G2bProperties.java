package com.bidradar.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@Getter
@Setter
@ConfigurationProperties(prefix = "app.g2b")
public class G2bProperties {
    private String baseUrl = "https://apis.data.go.kr/1230000/ad/BidPublicInfoService/";
    private String serviceKey = "";
    private int pageSize = 999;
    private String cron = "0 0 * * * *";
    private Duration connectTimeout = Duration.ofSeconds(5);
    private Duration readTimeout = Duration.ofSeconds(30);
    /** 참가가능지역·면허제한 조회의 최대 시도 횟수 (첫 시도 포함) */
    private int restrictionMaxAttempts = 3;
    private Duration restrictionRetryDelay = Duration.ofSeconds(3);
}
