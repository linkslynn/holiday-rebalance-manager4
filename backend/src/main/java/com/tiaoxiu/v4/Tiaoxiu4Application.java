package com.tiaoxiu.v4;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class Tiaoxiu4Application {
    public static void main(String[] args) {
        SpringApplication.run(Tiaoxiu4Application.class, args);
    }
}
