// ================================================================
// FILE: config/SecurityConfig.java  — FINAL
// ================================================================


package com.tamsen.rfidreport.config;

import jakarta.annotation.PostConstruct;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * SecurityConfig — updated with company-level routes.
 *
 * New role: COMPANY_ADMIN
 * New routes:
 *   /api/tenants/{tenantId}/companies/**
 */
@Configuration
@EnableMethodSecurity(prePostEnabled = true)
public class SecurityConfig {

    private final JwtAuthFilter               jwtAuthFilter;
    private final JwtAuthenticationEntryPoint jwtEntryPoint;

    public SecurityConfig(JwtAuthFilter jwtAuthFilter,
                          JwtAuthenticationEntryPoint jwtEntryPoint) {
        this.jwtAuthFilter = jwtAuthFilter;
        this.jwtEntryPoint = jwtEntryPoint;
    }

    @PostConstruct
    public void init() {
        System.out.println("✅ SecurityConfig loaded — Multi-Tenant + Multi-Company RBAC");
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> {})
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .exceptionHandling(ex -> ex.authenticationEntryPoint(jwtEntryPoint))
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth

                        // ── PUBLIC ───────────────────────────────────────────────────────
                        .requestMatchers(HttpMethod.POST,    "/api/auth/login").permitAll()
                        .requestMatchers(HttpMethod.POST,    "/api/auth/generateToken").permitAll()
                        .requestMatchers(HttpMethod.GET,     "/api/auth/clients").permitAll()
                        .requestMatchers(HttpMethod.POST,    "/api/auth/refresh-token").permitAll()
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()

                        // Active Units is a system-level configuration module.
                        .requestMatchers(HttpMethod.GET,    "/api/active-units-report").hasRole("MASTERADMIN")
                        .requestMatchers(HttpMethod.POST,   "/api/active-units").hasRole("MASTERADMIN")
                        .requestMatchers(HttpMethod.PUT,    "/api/active-units/{id}").hasRole("MASTERADMIN")
                        .requestMatchers(HttpMethod.PATCH,  "/api/active-units/{id}").hasRole("MASTERADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/active-units/{id}").hasRole("MASTERADMIN")

                        // ── TENANT CRUD (MASTERADMIN only) ───────────────────────────────
                        .requestMatchers(HttpMethod.POST,    "/api/tenants").hasRole("MASTERADMIN")
                        .requestMatchers(HttpMethod.PUT,     "/api/tenants/{tenantId}").hasRole("MASTERADMIN")
                        .requestMatchers(HttpMethod.DELETE,  "/api/tenants/{tenantId}").hasRole("MASTERADMIN")
                        .requestMatchers(HttpMethod.PATCH,   "/api/tenants/{tenantId}/activate").hasRole("MASTERADMIN")
                        .requestMatchers(HttpMethod.PATCH,   "/api/tenants/{tenantId}/deactivate").hasRole("MASTERADMIN")

                        // ── TENANT READ (MASTERADMIN + SUPERADMIN) ───────────────────────
                        .requestMatchers(HttpMethod.GET,     "/api/tenants").hasAnyRole("MASTERADMIN","SUPERADMIN","SUPER_ADMIN")
                        .requestMatchers(HttpMethod.GET,     "/api/tenants/{tenantId}").hasAnyRole("MASTERADMIN","SUPERADMIN","SUPER_ADMIN")

                        // ── COMPANY CRUD (RBAC-008: service-level permission checks) ──────────
                        .requestMatchers(HttpMethod.POST,    "/api/tenants/{tenantId}/companies").authenticated()
                        .requestMatchers(HttpMethod.GET,     "/api/tenants/{tenantId}/companies").authenticated()
                        .requestMatchers(HttpMethod.GET,     "/api/tenants/{tenantId}/companies/{companyId}").authenticated()
                        .requestMatchers(HttpMethod.PUT,     "/api/tenants/{tenantId}/companies/{companyId}").authenticated()
                        .requestMatchers(HttpMethod.DELETE,  "/api/tenants/{tenantId}/companies/{companyId}").authenticated()
                        .requestMatchers(HttpMethod.PATCH,   "/api/tenants/{tenantId}/companies/{companyId}/activate").authenticated()
                        .requestMatchers(HttpMethod.PATCH,   "/api/tenants/{tenantId}/companies/{companyId}/deactivate").authenticated()
                        .requestMatchers(HttpMethod.PATCH,   "/api/tenants/{tenantId}/companies/{companyId}/unlink-region").authenticated()

                        // ── BRANCHES under COMPANY ───────────────────────────────────────
                        .requestMatchers("/api/tenants/{tenantId}/companies/{companyId}/branches/**")
                        .hasAnyRole("MASTERADMIN","SUPERADMIN","SUPER_ADMIN","COMPANY_ADMIN","BRANCH_MANAGER")

                        // ── USERS under COMPANY ──────────────────────────────────────────
                        .requestMatchers("/api/tenants/{tenantId}/companies/{companyId}/users/**")
                        .hasAnyRole("MASTERADMIN","SUPERADMIN","SUPER_ADMIN","COMPANY_ADMIN")

                        // ── LEGACY BRANCH MANAGEMENT ─────────────────────────────────────
                        .requestMatchers("/api/tenants/{tenantId}/branches/**").hasAnyRole("MASTERADMIN","SUPERADMIN","SUPER_ADMIN")
                        .requestMatchers("/api/tenant-branches/**").hasAnyRole("MASTERADMIN","SUPERADMIN","SUPER_ADMIN")

                        // ── USER MANAGEMENT (legacy tenant-scoped) ───────────────────────
                        .requestMatchers("/api/tenants/{tenantId}/users/**").hasAnyRole("MASTERADMIN","SUPERADMIN","SUPER_ADMIN")

                        // ── ROLE MANAGEMENT ──────────────────────────────────────────────
                        .requestMatchers(HttpMethod.GET,     "/api/auth/Allrole").hasAnyRole("MASTERADMIN","SUPERADMIN","SUPER_ADMIN","ADMIN","COMPANY_ADMIN")
                        .requestMatchers(HttpMethod.GET,     "/api/auth/roles").hasAnyRole("MASTERADMIN","SUPERADMIN","SUPER_ADMIN","ADMIN","COMPANY_ADMIN")
                        .requestMatchers(HttpMethod.POST,    "/api/auth/createRole").hasAnyRole("MASTERADMIN","SUPERADMIN","SUPER_ADMIN")
                        .requestMatchers(HttpMethod.PUT,     "/api/auth/roles/{id}").hasAnyRole("MASTERADMIN","SUPERADMIN","SUPER_ADMIN")
                        .requestMatchers(HttpMethod.DELETE,  "/api/auth/roles/{id}").hasAnyRole("MASTERADMIN","SUPERADMIN","SUPER_ADMIN")
                        .requestMatchers(HttpMethod.PUT,     "/api/auth/roles/{id}/status").hasAnyRole("MASTERADMIN","SUPERADMIN","SUPER_ADMIN")

                        // ── PERMISSIONS + MODULES ────────────────────────────────────────
                        .requestMatchers("/api/auth/createPermission").hasAnyRole("MASTERADMIN","SUPERADMIN","SUPER_ADMIN")
                        .requestMatchers("/api/module/**").authenticated()
                                // ────────────────────────────────────────────────────────────────
// ASSESSMENT MODULE
// ────────────────────────────────────────────────────────────────

// Student registration (Public)
                                .requestMatchers(HttpMethod.POST, "/api/registrations").permitAll()

// Student opens registration form
                                .requestMatchers(HttpMethod.GET, "/api/registration-forms/session/**").permitAll()

// Student submits assessment
                                .requestMatchers(HttpMethod.POST, "/api/assessments/submit").permitAll()

// Admin-only Assessment APIs
                                .requestMatchers("/api/sessions/**").authenticated()
                                .requestMatchers("/api/registration-forms/**").authenticated()
                                .requestMatchers("/api/registrations/**").authenticated()
                                .requestMatchers("/api/attendance/**").authenticated()
                                .requestMatchers("/api/assessments/**").authenticated()
                                .requestMatchers("/api/certificates/**").authenticated()
                                .requestMatchers("/api/certificate-templates/**").authenticated()
                                .requestMatchers("/api/files/**").authenticated()
                                .requestMatchers("/api/dashboard/**").authenticated()
                                .requestMatchers("/api/assessments/*/attempts").authenticated()
                        // ── EVERYTHING ELSE ──────────────────────────────────────────────
                        .anyRequest().authenticated()
                )
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class)
                .headers(h -> h.frameOptions(f -> f.disable()));

        return http.build();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration cfg) throws Exception {
        return cfg.getAuthenticationManager();
    }

    @Bean
    public PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }
}



















/*   // recent code for the emergency backup

package com.tamsen.rfidreport.config;

import jakarta.annotation.PostConstruct;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableMethodSecurity(prePostEnabled = true)
public class SecurityConfig {

    private final JwtAuthFilter               jwtAuthFilter;
    private final JwtAuthenticationEntryPoint jwtEntryPoint;

    public SecurityConfig(JwtAuthFilter jwtAuthFilter,
                          JwtAuthenticationEntryPoint jwtEntryPoint) {
        this.jwtAuthFilter = jwtAuthFilter;
        this.jwtEntryPoint = jwtEntryPoint;
    }

    @PostConstruct
    public void init() { System.out.println("✅ SecurityConfig loaded — Multi-Tenant RBAC"); }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> {})
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .exceptionHandling(ex -> ex.authenticationEntryPoint(jwtEntryPoint))
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth

                        // PUBLIC
                        .requestMatchers(HttpMethod.POST,    "/api/auth/login").permitAll()
                        .requestMatchers(HttpMethod.POST,    "/api/auth/generateToken").permitAll()
                        .requestMatchers(HttpMethod.GET,     "/api/auth/clients").permitAll()
                        .requestMatchers(HttpMethod.POST,    "/api/auth/refresh-token").permitAll()
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()

                        // MASTERADMIN only — tenant CRUD, super admin creation
                        .requestMatchers(HttpMethod.POST,    "/api/tenants").hasRole("MASTERADMIN")
                        .requestMatchers(HttpMethod.PUT,     "/api/tenants/{tenantId}").hasRole("MASTERADMIN")
                        .requestMatchers(HttpMethod.DELETE,  "/api/tenants/{tenantId}").hasRole("MASTERADMIN")
                        .requestMatchers(HttpMethod.PATCH,   "/api/tenants/{tenantId}/activate").hasRole("MASTERADMIN")
                        .requestMatchers(HttpMethod.PATCH,   "/api/tenants/{tenantId}/deactivate").hasRole("MASTERADMIN")

                        // MASTERADMIN + SUPERADMIN — tenant reads
                        .requestMatchers(HttpMethod.GET,     "/api/tenants").hasAnyRole("MASTERADMIN", "SUPERADMIN", "SUPER_ADMIN")
                        .requestMatchers(HttpMethod.GET,     "/api/tenants/{tenantId}").hasAnyRole("MASTERADMIN", "SUPERADMIN", "SUPER_ADMIN")

                        // Branch management
                        .requestMatchers("/api/tenants/{tenantId}/branches/**").hasAnyRole("MASTERADMIN", "SUPERADMIN", "SUPER_ADMIN")
                        .requestMatchers("/api/tenant-branches/**").hasAnyRole("MASTERADMIN", "SUPERADMIN", "SUPER_ADMIN")

                        // User management
                        .requestMatchers("/api/tenants/{tenantId}/users/**").hasAnyRole("MASTERADMIN", "SUPERADMIN", "SUPER_ADMIN")

                        // Role management
                        .requestMatchers(HttpMethod.GET,     "/api/auth/Allrole").hasAnyRole("MASTERADMIN", "SUPERADMIN", "SUPER_ADMIN", "ADMIN")
                        .requestMatchers(HttpMethod.GET,     "/api/auth/roles").hasAnyRole("MASTERADMIN", "SUPERADMIN", "SUPER_ADMIN", "ADMIN")
                        .requestMatchers(HttpMethod.POST,    "/api/auth/createRole").hasAnyRole("MASTERADMIN", "SUPERADMIN", "SUPER_ADMIN")
                        .requestMatchers(HttpMethod.PUT,     "/api/auth/roles/{id}").hasAnyRole("MASTERADMIN", "SUPERADMIN", "SUPER_ADMIN")
                        .requestMatchers(HttpMethod.DELETE,  "/api/auth/roles/{id}").hasAnyRole("MASTERADMIN", "SUPERADMIN", "SUPER_ADMIN")
                        .requestMatchers(HttpMethod.PUT,     "/api/auth/roles/{id}/status").hasAnyRole("MASTERADMIN", "SUPERADMIN", "SUPER_ADMIN")

                        // Permission + Module
                        .requestMatchers("/api/auth/createPermission").hasAnyRole("MASTERADMIN", "SUPERADMIN", "SUPER_ADMIN")
                        .requestMatchers("/api/module/**").authenticated()

                        // Everything else
                        .anyRequest().authenticated()
                )
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class)
                .headers(h -> h.frameOptions(f -> f.disable()));

        return http.build();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration cfg) throws Exception {
        return cfg.getAuthenticationManager();
    }

    @Bean
    public PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }
}
*/














/*
package com.tamsen.rfidreport.config;

import jakarta.annotation.PostConstruct;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.servlet.util.matcher.MvcRequestMatcher;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.web.servlet.handler.HandlerMappingIntrospector;

@Configuration
public class SecurityConfig {

    private final JwtAuthFilter jwtAuthFilter;
    private final JwtAuthenticationEntryPoint jwtAuthenticationEntryPoint;

    public SecurityConfig(JwtAuthFilter jwtAuthFilter, JwtAuthenticationEntryPoint jwtAuthenticationEntryPoint) {
        this.jwtAuthFilter = jwtAuthFilter;
        this.jwtAuthenticationEntryPoint = jwtAuthenticationEntryPoint;
    }

    @PostConstruct
    public void init() {
        System.out.println("LOADED MAIN SECURITY CONFIG");
    }



    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {

        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> {}) // uses your CorsConfig
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                //.exceptionHandling(ex -> ex.authenticationEntryPoint(jwtAuthenticationEntryPoint))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/api/auth/register").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/generateToken").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                        // ── ADD THIS — required for login dropdown ──
                        .requestMatchers(HttpMethod.GET, "/api/auth/clients").permitAll()

                        // ─── Super-admin only routes ──────────────────────
                        // Tenant and branch management
                        .requestMatchers("/api/tenants/**").hasAnyRole("SUPER_ADMIN", "ADMIN")
                        .requestMatchers("/api/branches/**").hasAnyRole("SUPER_ADMIN", "ADMIN")

                        .anyRequest().authenticated()
                )
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class)
                .headers(headers -> headers.frameOptions(frame -> frame.disable()));

        return http.build();
    }


    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }


    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}

*/
