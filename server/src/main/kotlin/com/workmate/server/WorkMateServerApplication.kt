package com.workmate.server

import com.workmate.app.core.util.TimeProvider
import com.workmate.app.server.AccessTokenIssuer
import com.workmate.app.server.IssuedToken
import com.workmate.app.server.WorkMateService
import com.workmate.server.config.WorkMateProperties
import com.workmate.server.persistence.JpaStore
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.runApplication
import org.springframework.context.annotation.Bean
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.oauth2.jose.jws.MacAlgorithm
import org.springframework.security.oauth2.jwt.JwsHeader
import org.springframework.security.oauth2.jwt.JwtClaimsSet
import org.springframework.security.oauth2.jwt.JwtEncoder
import org.springframework.security.oauth2.jwt.JwtEncoderParameters
import java.time.Instant
import java.time.ZoneId

@SpringBootApplication
@EnableConfigurationProperties(WorkMateProperties::class)
class WorkMateServerApplication {

    /** Overridden in tests with a fixed clock; the office's time zone decides what "today" is. */
    @Bean
    fun timeProvider(props: WorkMateProperties): TimeProvider = object : TimeProvider {
        private val zone = ZoneId.of(props.zone)
        override fun now(): Instant = Instant.now()
        override fun zone(): ZoneId = zone
    }

    @Bean fun passwordEncoder(): PasswordEncoder = BCryptPasswordEncoder()

    /** Short-lived signed JWT: subject = employee id, plus the role for logging and clients. */
    @Bean
    fun accessTokenIssuer(encoder: JwtEncoder, props: WorkMateProperties, time: TimeProvider) = AccessTokenIssuer { user ->
        val now = time.now()
        val seconds = props.accessTokenMinutes * 60
        val claims = JwtClaimsSet.builder()
            .issuer("workmate")
            .subject(user.id)
            .issuedAt(now)
            .expiresAt(now.plusSeconds(seconds))
            .claim("role", user.user.role)
            .build()
        val token = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).tokenValue
        IssuedToken(token, seconds)
    }

    @Bean
    fun workMateService(store: JpaStore, time: TimeProvider, encoder: PasswordEncoder, issuer: AccessTokenIssuer) =
        WorkMateService(store, time, { raw, hash -> encoder.matches(raw, hash) }, issuer)
}

@Suppress("SpreadOperator")      // Spring Boot's own entry-point idiom
fun main(args: Array<String>) {
    runApplication<WorkMateServerApplication>(*args)
}
