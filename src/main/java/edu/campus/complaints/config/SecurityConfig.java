package edu.campus.complaints.config;

import edu.campus.complaints.repo.UserRepository;
import edu.campus.complaints.security.AppUserDetailsService;
import edu.campus.complaints.security.PasswordChangeFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    static final String CSP = "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data: blob:; "
            + "font-src 'self'; connect-src 'self'; object-src 'none'; frame-ancestors 'none'; base-uri 'self'; form-action 'self'";

    @Bean
    PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(12); }

    @Bean
    SecurityContextRepository securityContextRepository() { return new HttpSessionSecurityContextRepository(); }

    @Bean
    AuthenticationManager authenticationManager(AppUserDetailsService uds, PasswordEncoder encoder) {
        DaoAuthenticationProvider p = new DaoAuthenticationProvider(uds);
        p.setPasswordEncoder(encoder);
        return new ProviderManager(p);
    }

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http, SecurityContextRepository repo, UserRepository users) throws Exception {
        http
            .securityContext(c -> c.securityContextRepository(repo))
            .csrf(c -> c.spa())
            .sessionManagement(s -> s
                .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED)
                .sessionFixation(f -> f.changeSessionId())
                .maximumSessions(5))
            .headers(h -> h
                .contentSecurityPolicy(csp -> csp.policyDirectives(CSP))
                .referrerPolicy(r -> r.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                .frameOptions(f -> f.deny())
                .permissionsPolicyHeader(p -> p.policy("camera=(), microphone=(), geolocation=(), payment=()")))
            .authorizeHttpRequests(a -> a
                .requestMatchers("/api/public/**", "/actuator/health").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/auth/login", "/api/auth/register", "/api/auth/logout").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/auth/me", "/api/auth/csrf").permitAll()
                .requestMatchers("/api/admin/**", "/admin/**").hasRole("ADMIN")
                .requestMatchers("/api/department/**", "/department/**").hasRole("DEPARTMENT")
                .requestMatchers("/api/student/**", "/student/**").hasRole("STUDENT")
                .requestMatchers("/api/**").authenticated()
                .anyRequest().permitAll())
            .exceptionHandling(e -> e
                .authenticationEntryPoint((req, res, ex) -> unauthenticated(req, res))
                .accessDeniedHandler((req, res, ex) -> denied(req, res)))
            .formLogin(f -> f.disable())
            .httpBasic(b -> b.disable())
            .logout(l -> l.disable())
            .addFilterAfter(new PasswordChangeFilter(users), AnonymousAuthenticationFilter.class);
        return http.build();
    }

    private static void unauthenticated(HttpServletRequest req, HttpServletResponse res) throws IOException {
        String path = req.getRequestURI();
        if (path.startsWith("/api/")) {
            json(res, 401, "UNAUTHENTICATED", "Please sign in");
            return;
        }
        String loginPage = "/student-login.html";
        if (path.equals("/admin") || path.startsWith("/admin/")) {
            loginPage = "/admin-login.html";
        } else if (path.equals("/department") || path.startsWith("/department/")) {
            loginPage = "/department-login.html";
        }
        String query = req.getQueryString();
        String destination = query == null ? path : path + "?" + query;
        res.sendRedirect(loginPage + "?next="
                + java.net.URLEncoder.encode(destination, java.nio.charset.StandardCharsets.UTF_8));
    }

    private static void denied(HttpServletRequest req, HttpServletResponse res) throws IOException {
        if (req.getRequestURI().startsWith("/api/")) {
            json(res, 403, "FORBIDDEN", "You do not have access to this resource");
        } else {
            res.sendRedirect("/?denied=1");
        }
    }

    private static void json(HttpServletResponse res, int status, String code, String msg) throws IOException {
        res.setStatus(status);
        res.setContentType("application/json");
        res.getWriter().write("{\"error\":\"" + code + "\",\"message\":\"" + msg + "\"}");
    }
}
