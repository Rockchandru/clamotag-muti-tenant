package com.tamsen.rfidreport;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.web.client.RestTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@SpringBootApplication  
// Scans all subpackages under com.tamsen.rfidreport
@EnableAsync
@ComponentScan(basePackages = "com.tamsen")
// Enables scheduled tasks like cron jobs
public class TamsenRfidApplication {

    private static final Logger logger = LoggerFactory.getLogger(TamsenRfidApplication.class);

    public static void main(String[] args) {
        logger.info("🚀 Starting TamsenRfidApplication...");
        SpringApplication.run(TamsenRfidApplication.class, args);
        logger.info("✅ TamsenRfidApplication started successfully.");
    }

    @Bean
    public RestTemplate restTemplate() {
        return new RestTemplate();
    }
}
