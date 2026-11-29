package com.batchbeam.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.scheduling.annotation.EnableScheduling;

    @SpringBootApplication(scanBasePackages = {"com.batchbeam.api", "com.batchbeam.common"})    @EnableScheduling
    @ConfigurationPropertiesScan
    @EnableJpaRepositories(basePackages = {"com.batchbeam.api", "com.batchbeam.common"})
    @EntityScan(basePackages = {"com.batchbeam.api", "com.batchbeam.common"})
    public class ApiApplication {

	public static void main(String[] args) {
		SpringApplication.run(ApiApplication.class, args);
	}

}
