package com.chaeyeongmin.van_sim;

import com.chaeyeongmin.van_sim.support.PostgresTestcontainersConfig;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest
@Import(PostgresTestcontainersConfig.class)
class VanSimulatorApplicationTest {

    @Test
    void contextLoadsWithPostgres() {
    }
}
