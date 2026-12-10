package com.workmate.server.config

import com.fasterxml.jackson.databind.ObjectMapper
import com.nimbusds.jose.jwk.source.ImmutableSecret
import com.workmate.app.core.network.ErrorDto
import com.workmate.app.core.util.TimeProvider
import jakarta.servlet.http.HttpServletResponse
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator
import org.springframework.security.oauth2.jose.jws.MacAlgorithm
import org.springframework.security.oauth2.jwt.JwtDecoder
import org.springframework.security.oauth2.jwt.JwtEncoder
import org.springframework.security.oauth2.jwt.JwtIssuerValidator
import org.springframework.security.oauth2.jwt.JwtTimestampValidator
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder
import org.springframework.security.web.SecurityFilterChain
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/**
 * Stateless JWT security. Access tokens are HS256-signed and validated on every request; refresh
 * tokens are opaque random values kept in the database and rotated on every use (see
 * WorkMateService). Errors are JSON in the same {code, message} shape the app already understands.
 */
@Configuration
class SecurityConfig(private val props: WorkMateProperties) {

    private fun key(): SecretKey {
        val bytes = props.jwtSecret.toByteArray()
        require(bytes.size >= 32) { "workmate.jwt-secret (JWT_SECRET) must be at least 32 bytes" }
        return SecretKeySpec(bytes, "HmacSHA256")
    }

    @Bean fun jwtEncoder(): JwtEncoder = NimbusJwtEncoder(ImmutableSecret(key()))

    @Bean
    fun jwtDecoder(time: TimeProvider): JwtDecoder = NimbusJwtDecoder.withSecretKey(key()).macAlgorithm(MacAlgorithm.HS256).build().apply {
        // Expiry is checked against the server's TimeProvider, so tests can move the clock forward
        val clock = object : Clock() {
            override fun getZone(): ZoneId = time.zone()
            override fun withZone(zone: ZoneId?): Clock = this
            override fun instant(): Instant = time.now()
        }
        setJwtValidator(DelegatingOAuth2TokenValidator(JwtTimestampValidator(Duration.ZERO).apply { setClock(clock) }, JwtIssuerValidator("workmate")))
    }

    @Bean
    fun filterChain(http: HttpSecurity, mapper: ObjectMapper): SecurityFilterChain {
        fun HttpServletResponse.json(status: Int, code: String, message: String) {
            this.status = status
            contentType = MediaType.APPLICATION_JSON_VALUE
            writer.write(mapper.writeValueAsString(ErrorDto(code, message)))
        }
        http
            .csrf { it.disable() }                                   // no cookies: bearer tokens only
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .authorizeHttpRequests {
                it.requestMatchers(HttpMethod.POST, "/auth/login", "/auth/refresh").permitAll()
                it.requestMatchers("/actuator/health/**", "/actuator/info", "/error").permitAll()
                it.anyRequest().authenticated()
            }
            .oauth2ResourceServer { rs ->
                rs.jwt { }
                rs.authenticationEntryPoint { _, response, _ -> response.json(401, "UNAUTHORIZED", "Missing, invalid or expired token") }
            }
            .exceptionHandling { eh ->
                eh.authenticationEntryPoint { _, response, _ -> response.json(401, "UNAUTHORIZED", "Missing, invalid or expired token") }
                eh.accessDeniedHandler { _, response, _ -> response.json(403, "FORBIDDEN", "Not allowed") }
            }
            .headers { h -> h.contentSecurityPolicy { it.policyDirectives("default-src 'none'") } }
        return http.build()
    }
}
