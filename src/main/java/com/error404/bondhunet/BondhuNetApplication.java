package com.error404.bondhunet;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class BondhuNetApplication {

    public static void main(String[] args) {
        SpringApplication.run(BondhuNetApplication.class, args);
    }
}
