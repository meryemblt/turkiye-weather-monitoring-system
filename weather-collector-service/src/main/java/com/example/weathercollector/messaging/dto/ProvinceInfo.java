package com.example.weathercollector.messaging.dto;

public record ProvinceInfo(
        int plateCode,
        String name,
        double latitude,
        double longitude) {
}
