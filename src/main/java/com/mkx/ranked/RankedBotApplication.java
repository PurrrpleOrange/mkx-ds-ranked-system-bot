package com.mkx.ranked;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class RankedBotApplication {

    public static void main(String[] args) {
        SpringApplication.run(RankedBotApplication.class, args);
    }
}