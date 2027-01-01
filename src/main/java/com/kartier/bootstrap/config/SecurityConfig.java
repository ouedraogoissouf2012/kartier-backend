package com.kartier.bootstrap.config;

import com.kartier.infrastructure.security.JwtAuthenticationFilter;
import com.kartier.infrastructure.security.PointEntreeAuthentification;
import com.kartier.web.config.IdentifiantCorrelation;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.servlet.HandlerExceptionResolver;

import java.util.List;

import static com.kartier.web.pagination.PaginationHttp.ENTETE_CURSEUR_SUIVANT;

@Configuration
@EnableConfigurationProperties(OriginesNavigateur.class)
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final HandlerExceptionResolver resolveurErreurs;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter,
                          @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolveurErreurs) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.resolveurErreurs = resolveurErreurs;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
            .csrf(AbstractHttpConfigurer::disable)
            .cors(Customizer.withDefaults())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(
                    "/api/v1/auth/**",
                    "/swagger-ui/**",
                    "/swagger-ui.html",
                    "/v3/api-docs/**",
                    "/webjars/**"
                ).permitAll()
                .anyRequest().authenticated()
            )
            // #29 : un jeton refusé par son compte (désactivé, révoqué) reçoit ce refus sur un endpoint protégé.
            .exceptionHandling(erreurs -> erreurs.authenticationEntryPoint(new PointEntreeAuthentification(resolveurErreurs)))
            .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
            .build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * CORS de l'API : origines de la configuration ({@link OriginesNavigateur}, #34), comparées à l'identique ; ce sont aussi
     * celles de la poignée de main du WebSocket ({@link WebSocketConfig}). Spring Security retrouve cette source par le NOM
     * du bean ({@code corsConfigurationSource}, {@code cors(withDefaults())}) : le contexte en a une autre,
     * {@code mvcHandlerMappingIntrospector}, qui ne connaît aucune origine.
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource(OriginesNavigateur origines) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(origines.originesAutorisees());
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        // #28 : le client web lit l'identifiant de corrélation d'une réponse (également dans le corps d'une erreur) ;
        // #32 : et le curseur de la page suivante d'une liste.
        config.setExposedHeaders(List.of(IdentifiantCorrelation.ENTETE, ENTETE_CURSEUR_SUIVANT));
        config.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }
}
