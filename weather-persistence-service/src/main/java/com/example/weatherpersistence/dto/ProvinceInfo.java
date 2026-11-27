package com.example.weatherpersistence.dto;

public record ProvinceInfo(
        int plateCode,
        String name,
        double latitude,
        double longitude) {
}