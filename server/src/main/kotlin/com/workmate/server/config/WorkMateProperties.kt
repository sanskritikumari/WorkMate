package com.workmate.server.config

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "workmate")
data class WorkMateProperties(
    val jwtSecret: String = "",
    val accessTokenMinutes: Long = 15,
    val demoData: Boolean = false,
    val zone: String = "Asia/Kolkata",
    val office: Office = Office(),
    val entitlements: Map<String, Double> = mapOf("CASUAL" to 12.0, "SICK" to 10.0, "EARNED" to 18.0)
) {
    data class Office(
        val name: String = "WorkMate HQ",
        val latitude: Double = 12.9716,
        val longitude: Double = 77.5946,
        val radiusMeters: Double = 200.0,
        val workdayStart: String = "09:30",
        val graceMinutes: Long = 15,
        val standardHours: Double = 8.0
    )
}
