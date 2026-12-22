package com.spring.app;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

import java.util.TimeZone;

@SpringBootApplication
@ConfigurationPropertiesScan
public class SpringAppApplication {

    public static void main(String[] args) {
        useUtc();
        SpringApplication.run(SpringAppApplication.class, args);
    }

    /**
     * Run in UTC regardless of the server's zone. Must happen before Spring starts:
     * JDBC drivers and Hibernate read the default zone once, and changing it later
     * shifts dates by the zone offset (an invoice on Dec 1 read back as Nov 30).
     */
    public static void useUtc() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        System.setProperty("user.timezone", "UTC");
    }
}
