package com.batchbeam.api;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest
@Import(TestContainersConfiguration.class)
class ApiApplicationTests extends IntegrationTest {

	@Test
	void contextLoads() {
	}

}
