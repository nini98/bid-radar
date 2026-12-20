package com.bidradar.migration;

import com.bidradar.common.config.ClockConfig;
import com.bidradar.config.JpaConfig;
import com.bidradar.support.IntegrationTestBase;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/** V24가 기존 공고의 차수를 원본 데이터로 채우고, 처음 받은 행이 취소공고인 공고를 취소 상태로 바꾸는지 실제 DB로 확인한다 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({JpaConfig.class, ClockConfig.class})
class NoticeRevisionMigrationTest extends IntegrationTestBase {

    @Autowired
    EntityManager entityManager;

    @Test
    @DisplayName("V24는 원본 데이터의 차수를 채우고, 취소공고였던 진행 중 공고만 취소 상태로 바꾼다")
    void V24가_차수와_취소_상태를_채운다() throws IOException {
        // given: 마이그레이션 이후에 저장된 공고라 차수가 기본값(0)이다
        insert("V24-REG", "{\"bidNtceOrd\":\"000\",\"ntceKindNm\":\"등록공고\"}");
        insert("V24-CHG", "{\"bidNtceOrd\":\"002\",\"ntceKindNm\":\"변경공고\"}");
        insert("V24-CNL", "{\"bidNtceOrd\":\"001\",\"ntceKindNm\":\"취소공고\"}");
        insert("V24-BAD", "{\"bidNtceOrd\":\"abc\"}");

        // when: V24의 채우기 문장을 다시 실행한다
        for (String statement : updateStatements()) {
            entityManager.createNativeQuery(statement).executeUpdate();
        }

        // then
        assertThat(row("V24-REG")).containsExactly(0, "OPEN");
        assertThat(row("V24-CHG")).containsExactly(2, "OPEN");
        assertThat(row("V24-CNL")).containsExactly(1, "CANCELED");
        assertThat(row("V24-BAD")).containsExactly(0, "OPEN");
    }

    private void insert(String externalNoticeId, String rawData) {
        entityManager.createNativeQuery("""
                        INSERT INTO bid_notices (external_notice_id, source, title, status, raw_data, collected_at, created_at, updated_at)
                        VALUES (:id, 'G2B', '테스트 공고', 'OPEN', CAST(:raw AS jsonb), now(), now(), now())
                        """)
                .setParameter("id", externalNoticeId)
                .setParameter("raw", rawData)
                .executeUpdate();
    }

    private Object[] row(String externalNoticeId) {
        Object[] row = (Object[]) entityManager.createNativeQuery(
                        "SELECT notice_order, status FROM bid_notices WHERE external_notice_id = :id")
                .setParameter("id", externalNoticeId)
                .getSingleResult();
        return new Object[]{((Number) row[0]).intValue(), row[1]};
    }

    private static List<String> updateStatements() throws IOException {
        String sql = new ClassPathResource("db/migration/V24__add_notice_order_and_attachment_superseded.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        String withoutComments = Arrays.stream(sql.split("\n"))
                .filter(line -> !line.trim().startsWith("--"))
                .collect(Collectors.joining("\n"));
        return Arrays.stream(withoutComments.split(";"))
                .map(String::trim)
                .filter(statement -> statement.startsWith("UPDATE"))
                .toList();
    }
}
