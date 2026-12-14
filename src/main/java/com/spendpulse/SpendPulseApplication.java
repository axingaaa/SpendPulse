package com.spendpulse;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * SpendPulse entry point.
 *
 * Zero configuration: sqlite-jdbc does not create parent directories for the database file,
 * so ./data is created before the DataSource is initialized.
 */
@SpringBootApplication
@EnableScheduling
public class SpendPulseApplication {

    public static void main(String[] args) throws Exception {
        Path dataDir = Path.of("./data");
        if (!Files.exists(dataDir)) {
            Files.createDirectories(dataDir);
        }
        SpringApplication.run(SpendPulseApplication.class, args);
    }
}
