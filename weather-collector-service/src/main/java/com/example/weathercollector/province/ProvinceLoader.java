
package com.example.weathercollector.province;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Component
public class ProvinceLoader {

    private final JsonMapper jsonMapper;

    public ProvinceLoader(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    public List<Province> loadProvinces() {

        ClassPathResource resource = new ClassPathResource("data/provinces.json");

        try (InputStream inputStream = resource.getInputStream()) {

            List<Province> provinces = jsonMapper.readValue(
                    inputStream,
                    new TypeReference<List<Province>>() {
                    });

            validateProvinces(provinces);

            return provinces;

        } catch (IOException e) {

            throw new IllegalStateException(
                    "Province JSON file could not be read.",
                    e);
        }
    }

    private void validateProvinces(List<Province> provinces) {

        if (provinces == null || provinces.size() != 81) {
            throw new IllegalStateException(
                    "Expected 81 provinces.");
        }

        Set<Integer> plateCodes = new HashSet<>();

        for (Province province : provinces) {

            if (!plateCodes.add(province.getPlateCode())) {
                throw new IllegalStateException(
                        "Duplicate plate code: " +
                                province.getPlateCode());
            }

            if (province.getName() == null ||
                    province.getName().isBlank()) {
                throw new IllegalStateException(
                        "Province name cannot be empty.");
            }

            if (!Double.isFinite(province.getLatitude()) ||
                    !Double.isFinite(province.getLongitude()) ||
                    province.getLatitude() < -90 ||
                    province.getLatitude() > 90 ||
                    province.getLongitude() < -180 ||
                    province.getLongitude() > 180) {

                throw new IllegalStateException(
                        "Invalid coordinates: " +
                                province.getName());
            }
        }

        for (int code = 1; code <= 81; code++) {

            if (!plateCodes.contains(code)) {
                throw new IllegalStateException(
                        "Missing plate code: " + code);
            }
        }
    }
}
