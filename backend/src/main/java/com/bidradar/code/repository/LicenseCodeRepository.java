package com.bidradar.code.repository;

import com.bidradar.code.domain.LicenseCode;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface LicenseCodeRepository extends JpaRepository<LicenseCode, Long> {

    List<LicenseCode> findByCodeIn(Collection<String> codes);

    /** 이름이나 코드에 keyword가 들어간 면허. 이름순 */
    @Query("""
            select l from LicenseCode l
            where lower(l.name) like lower(concat('%', :keyword, '%')) escape '\\'
               or l.code like concat('%', :keyword, '%') escape '\\'
            order by l.name, l.code
            """)
    List<LicenseCode> search(@Param("keyword") String keyword, Pageable pageable);

    /** 처음 보는 코드만 추가한다. 이미 있으면 아무것도 하지 않는다 */
    @Modifying
    @Query(value = """
            INSERT INTO license_codes (code, name, created_at)
            VALUES (:code, :name, now())
            ON CONFLICT (code) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("code") String code, @Param("name") String name);
}
