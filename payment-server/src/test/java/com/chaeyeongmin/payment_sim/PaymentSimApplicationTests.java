package com.chaeyeongmin.payment_sim;

import com.chaeyeongmin.payment_sim.support.PostgresTestContainer;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest
@Import(PostgresTestContainer.class)
class PaymentSimApplicationTests {

	@Test
	void contextLoads() {
	}

}
