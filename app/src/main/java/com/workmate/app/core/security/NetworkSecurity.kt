package com.workmate.app.core.security

import com.workmate.app.BuildConfig
import okhttp3.CertificatePinner
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Certificate pinning for the live server. Pins come from the build (`workmate.certPins` Gradle
 * property, "host=sha256/AAA...;host=sha256/BBB..."), so a deployment can pin its own CA keys
 * without code changes. Pin at least two keys (current and backup) or a certificate rotation
 * would lock every user out. The demo build has no pins: it never leaves the phone.
 */
@Singleton
class NetworkSecurity @Inject constructor() {
    fun certificatePinner(spec: String = BuildConfig.CERT_PINS): CertificatePinner? {
        val pins = parse(spec)
        if (pins.isEmpty()) return null
        return CertificatePinner.Builder().apply { pins.forEach { (host, pin) -> add(host, pin) } }.build()
    }

    companion object {
        fun parse(spec: String): List<Pair<String, String>> = spec.split(';', ',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { entry ->
                val host = entry.substringBefore('=').trim()
                val pin = entry.substringAfter('=', "").trim()
                if (host.isEmpty() || !pin.startsWith("sha256/") || pin.length < 20) null else host to pin
            }
    }
}
