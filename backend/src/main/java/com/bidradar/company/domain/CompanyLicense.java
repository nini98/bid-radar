package com.bidradar.company.domain;

import com.bidradar.code.domain.LicenseCode;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.LocalDateTime;

/** 회사 보유 면허. 업종 제한은 면허 코드로 비교한다 (EPIC-02-company-license) */
@Getter
@Entity
@Table(
        name = "company_licenses",
        uniqueConstraints = @UniqueConstraint(name = "uk_company_licenses_company_license",
                columnNames = {"company_id", "license_code_id"})
)
@EntityListeners(AuditingEntityListener.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CompanyLicense {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_company_licenses_company"))
    private Company company;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "license_code_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_company_licenses_license_code"))
    private LicenseCode licenseCode;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public static CompanyLicense create(Company company, LicenseCode licenseCode) {
        CompanyLicense companyLicense = new CompanyLicense();
        companyLicense.company = company;
        companyLicense.licenseCode = licenseCode;
        return companyLicense;
    }
}
