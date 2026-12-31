package com.example.Learn.WaterDeliveryApp;

import com.example.Learn.WaterDeliveryApp.config.AppProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableConfigurationProperties(AppProperties.class)
@EnableScheduling
@EnableAsync
public class WaterDeliveryApp {

	public static void main(String[] args) {
		SpringApplication.run(WaterDeliveryApp.class, args);
	}
}
