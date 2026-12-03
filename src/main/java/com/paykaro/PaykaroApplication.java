package com.paykaro;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

import java.util.function.LongSupplier;

@SpringBootApplication
public class PaykaroApplication {

    public static void main(String[] args) {
        SpringApplication.run(PaykaroApplication.class, args);
    }

    @Bean
    LongSupplier clock() {
        return System::currentTimeMillis;
    }
}
