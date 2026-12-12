package com.moksh.walletwizzard;

import java.util.TimeZone;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableJpaAuditing
@EnableScheduling
@ConfigurationPropertiesScan
public class WalletwizzardApplication {

    public static void main(String[] args) {
        // "Today" (LocalDate.now()) drives net worth, card bills, statement and due dates. Users are in
        // India, so compute it in IST, not the server's zone (UTC on EC2 is still "yesterday" until 05:30 IST).
        TimeZone.setDefault(TimeZone.getTimeZone(System.getenv().getOrDefault("APP_TIMEZONE", "Asia/Kolkata")));
        SpringApplication.run(WalletwizzardApplication.class, args);
    }
}
