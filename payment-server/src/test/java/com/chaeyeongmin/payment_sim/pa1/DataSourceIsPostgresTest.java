package com.chaeyeongmin.payment_sim.pa1;

import com.chaeyeongmin.payment_sim.support.PostgresTestContainer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;

import javax.sql.DataSource;
import java.sql.Connection;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * PA1 공개 테스트: 프로파일 없이 뜬 컨텍스트가 PostgreSQL을 쓴다.
 */
@SpringBootTest
@Import(PostgresTestContainer.class)
class DataSourceIsPostgresTest {

    @Autowired
    private DataSource dataSource;

    @Autowired
    private Environment environment;

    @Test
    void 프로파일_없이_뜬_컨텍스트의_DataSource는_PostgreSQL이다() throws Exception {
        assertThat(environment.getActiveProfiles()).isEmpty();

        try (Connection connection = dataSource.getConnection()) {
            assertThat(connection.getMetaData().getDatabaseProductName()).isEqualTo("PostgreSQL");
        }
    }

    @Test
    void 기본_설정의_datasource_url은_PostgreSQL이다() {
        // 컨테이너 연결(@ServiceConnection)은 접속 정보만 바꾼다. 기본 설정 자체도 PostgreSQL이어야 한다.
        assertThat(environment.getProperty("spring.datasource.url")).startsWith("jdbc:postgresql:");
        assertThat(environment.getProperty("spring.sql.init.schema-locations")).isEqualTo("classpath:schema-postgres.sql");
        assertThat(environment.getProperty("spring.sql.init.continue-on-error", Boolean.class)).isFalse();
    }
}
