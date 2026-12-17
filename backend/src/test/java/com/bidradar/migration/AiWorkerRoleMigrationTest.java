package com.bidradar.migration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.DriverManager;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

// 계정은 PostgreSQL 서버 단위라, 공용 컨테이너의 계정 비밀번호를 바꾸지 않도록 별도 컨테이너를 쓴다.
@Testcontainers
class AiWorkerRoleMigrationTest {

    @Container
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Test
    @DisplayName("비밀번호에 작은따옴표가 있어도 마이그레이션되고 그 비밀번호로 접속된다")
    void 작은따옴표가_있는_비밀번호로_접속된다() throws Exception {
        // given
        String password = "abc'def";

        // when
        Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration")
                .placeholders(Map.of("aiWorkerDbPassword", password))
                .load()
                .migrate();

        // then
        try (Connection connection = DriverManager.getConnection(
                postgres.getJdbcUrl(), "bidradar_ai_worker", password)) {
            assertThat(connection.isValid(1)).isTrue();
        }
    }
}
