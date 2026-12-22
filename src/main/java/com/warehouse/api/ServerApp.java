package com.warehouse.api;

import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = "com.warehouse")
public class ServerApp {
    public static void main(String[] args) {
        org.springframework.boot.SpringApplication.run(ServerApp.class, args);
    }
}
