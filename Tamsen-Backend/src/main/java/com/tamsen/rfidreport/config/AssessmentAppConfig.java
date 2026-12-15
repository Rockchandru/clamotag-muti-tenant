package com.tamsen.rfidreport.config;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.hibernate6.Hibernate6Module;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/**
 * Assessment module configuration.
 *
 * NOTE: @EnableAsync and @EnableScheduling are already declared on
 *       TamsenRfidApplication — DO NOT duplicate them here.
 *
 * Registers a @Primary ObjectMapper that:
 *   1. Handles Java 8 LocalDate/LocalDateTime serialisation correctly.
 *   2. Handles Hibernate lazy-loaded proxies safely (FIX for
 *      "Type definition error: class ...ByteBuddyInterceptor").
 *      Without Hibernate6Module, any @ManyToOne/@OneToOne LAZY field
 *      accessed outside its original transaction returns a raw proxy
 *      object that Jackson cannot serialize. Hibernate6Module detects
 *      uninitialized proxies and serializes them as null instead of
 *      crashing, while initialized proxies serialize normally.
 */
@Configuration
public class AssessmentAppConfig {

    @Bean
    @Primary
    public ObjectMapper objectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

        // FIX: prevents ByteBuddyInterceptor serialization crash on lazy proxies
        Hibernate6Module hibernateModule = new Hibernate6Module();
        // Force-init lazy fields that ARE loaded; leave uninitialized ones as null
        hibernateModule.disable(Hibernate6Module.Feature.USE_TRANSIENT_ANNOTATION);
        mapper.registerModule(hibernateModule);

        return mapper;
    }
}