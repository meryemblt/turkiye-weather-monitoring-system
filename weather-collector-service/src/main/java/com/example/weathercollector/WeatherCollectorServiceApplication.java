package com.example.weathercollector;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class WeatherCollectorServiceApplication {

	public static void main(String[] args) {
		SpringApplication.run(WeatherCollectorServiceApplication.class, args);
	}

}
