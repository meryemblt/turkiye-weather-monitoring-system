
package com.example.weathercollector.province;

import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

@Component
public class ProvinceStartupCheck implements CommandLineRunner {

    private final ProvinceLoader provinceLoader;

    public ProvinceStartupCheck(ProvinceLoader provinceLoader) {
        this.provinceLoader = provinceLoader;
    }

    @Override
    public void run(String... args) {

        List<Province> provinces = provinceLoader.loadProvinces();

        System.out.println("Total provinces: " + provinces.size());

        Set<Integer> selectedPlates = Set.of(1, 6, 34, 81);

        for (Province province : provinces) {

            if (selectedPlates.contains(province.getPlateCode())) {

                System.out.println(
                        province.getPlateCode() + " - " +
                                province.getName() + " - " +
                                province.getLatitude() + " - " +
                                province.getLongitude());
            }
        }
    }
}
