package com.chaeyeongmin.payment_sim.recovery.ev01;

import com.chaeyeongmin.payment_sim.support.PostgresTestContainer;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import static org.assertj.core.api.Assertions.*;

class B13JdbcGuardIntegrationTest {
    @Test
    void actualBackendAndEveryConnectionGuardRejectMismatchedIdentity() throws Exception {
        try (var connection = PostgresTestContainer.openEmptyDatabaseConnection()) {
            var jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
            var cfg=B13RecoveryLauncher.JSON.createObjectNode();cfg.set("identity",B13RecoveryLauncher.JSON.readTree(jdbc.queryForObject(B13RecoveryLauncher.identitySql(),String.class)));
            B13RecoveryLauncher.identity(jdbc,cfg);
            jdbc.execute(B13RecoveryLauncher.connectionGuard(cfg));
            cfg.withObject("/identity").put("system","0");
            assertThatThrownBy(()->B13RecoveryLauncher.identity(jdbc,cfg)).hasMessageContaining("identity mismatch");
            assertThatThrownBy(()->jdbc.execute(B13RecoveryLauncher.connectionGuard(cfg))).hasMessageContaining("B13 backend mismatch");
            assertThat(jdbc.queryForObject("SELECT count(*) FROM information_schema.tables WHERE table_schema='public'",Integer.class)).isZero();
        }
    }
}
