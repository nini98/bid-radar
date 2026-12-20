package com.bidradar.code.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.LocalDateTime;

/**
 * 수집한 공고의 면허제한에 나온 나라장터 면허(업종) 코드. 회사가 보유 면허를 고르는 후보 목록이다.
 * 행은 수집 때 {@code LicenseCodeRepository.insertIfAbsent}로만 추가한다.
 */
@Getter
@Entity
@Table(name = "license_codes")
@EntityListeners(AuditingEntityListener.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LicenseCode {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "code", nullable = false, length = 20, unique = true)
    private String code;

    @Column(name = "name", nullable = false, length = 300)
    private String name;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public static LicenseCode create(String code, String name) {
        LicenseCode licenseCode = new LicenseCode();
        licenseCode.code = code;
        licenseCode.name = name;
        return licenseCode;
    }
}
