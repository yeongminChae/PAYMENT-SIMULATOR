package com.chaeyeongmin.payment_sim.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.PostgreSQLContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/**
 * 통합 테스트 공용 PostgreSQL 컨테이너.
 *
 * <p>JVM 하나에 컨테이너 하나만 띄운다. 테스트 클래스마다 새로 띄우지 않고,
 * {@code @Import(PostgresTestContainer.class)}를 붙인 모든 컨텍스트가 같은 DB를 쓴다.
 * 그래서 테스트는 고유 posTrx로 격리하고 테이블 전체를 지우지 않는다.
 *
 * <p>컨텍스트 캐시가 컨텍스트를 닫아도 다른 컨텍스트가 계속 쓰므로 빈 종료 때 멈추지 않는다
 * ({@code destroyMethod = ""}). 컨테이너는 JVM이 끝날 때 Testcontainers(Ryuk)가 정리한다.
 */
@TestConfiguration(proxyBeanMethods = false)
public class PostgresTestContainer {

    private static final PostgreSQLContainer<?> CONTAINER = new PostgreSQLContainer<>("postgres:17")
            .withDatabaseName("payment_sim_it")
            .withUsername("payment_sim_it")
            .withPassword("payment_sim_it");

    static {
        CONTAINER.start();
    }

    // 테이블이 없는 DB가 필요한 JDBC 검증은 같은 컨테이너의 기본 postgres DB를 사용한다.
    public static Connection openEmptyDatabaseConnection() throws SQLException {
        String url = "jdbc:postgresql://" + CONTAINER.getHost() + ":" + CONTAINER.getMappedPort(5432) + "/postgres";
        return DriverManager.getConnection(url, CONTAINER.getUsername(), CONTAINER.getPassword());
    }

    @Bean(destroyMethod = "")
    @ServiceConnection
    PostgreSQLContainer<?> paymentPostgresContainer() {
        return CONTAINER;
    }
}
