package com.bidradar.company.repository;

import com.bidradar.company.domain.CompanyLicense;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CompanyLicenseRepository extends JpaRepository<CompanyLicense, Long> {

    @EntityGraph(attributePaths = "licenseCode")
    List<CompanyLicense> findByCompanyIdOrderByIdAsc(Long companyId);

    void deleteAllByCompanyId(Long companyId);
}
