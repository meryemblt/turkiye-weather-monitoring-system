package com.example.weatherpersistence;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class WeatherPersistenceServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(
                WeatherPersistenceServiceApplication.class,
                args);
    }
}
