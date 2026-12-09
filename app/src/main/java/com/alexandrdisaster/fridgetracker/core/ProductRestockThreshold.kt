package com.alexandrdisaster.fridgetracker.core

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Base64
import java.util.Locale
import java.util.Properties

data class ProductRestockThreshold(val amount: Double, val unit: String) {
    init { require(amount.isFinite() && amount > 0 && unit.isNotBlank()) }
}

class ProductRestockThresholdStore(private val file: File) {
    @Synchronized fun list(): Map<String, ProductRestockThreshold> {
        val p = Properties()
        if (file.exists()) file.inputStream().use(p::load)
        return p.stringPropertyNames().filter { it.startsWith(PREFIX) }.mapNotNull { key ->
            val fields = p.getProperty(key).split('|')
            val amount = fields.getOrNull(0)?.toDoubleOrNull() ?: return@mapNotNull null
            val unit = fields.getOrNull(1)?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            runCatching { decode(key.removePrefix(PREFIX)) to ProductRestockThreshold(amount, unit) }.getOrNull()
        }.toMap()
    }

    @Synchronized fun disabled(): Set<String> {
        val p = Properties()
        if (file.exists()) file.inputStream().use(p::load)
        return p.stringPropertyNames().filter { it.startsWith(DISABLED) }
            .map { decode(it.removePrefix(DISABLED)) }.toSet()
    }

    @Synchronized fun save(name: String, threshold: ProductRestockThreshold?) {
        require(name.isNotBlank())
        val p = Properties()
        if (file.exists()) file.inputStream().use(p::load)
        val key = PREFIX + encode(normalize(name))
        if (threshold == null) {
            p.remove(key)
            p.setProperty(DISABLED + encode(normalize(name)), "true")
        } else {
            p.remove(DISABLED + encode(normalize(name)))
            p.setProperty(key, "${threshold.amount}|${threshold.unit}")
        }
        try {
            file.parentFile?.let { Files.createDirectories(it.toPath()) }
            val temp = Files.createTempFile(file.absoluteFile.parentFile.toPath(), "restock-", ".tmp")
            try {
                Files.newOutputStream(temp).use { p.store(it, "Fridge Tracker product restock thresholds") }
                try {
                    Files.move(temp, file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                    Files.move(temp, file.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
            } finally { Files.deleteIfExists(temp) }
        } catch (e: Exception) {
            throw IOException("Could not save restock threshold", e)
        }
    }

    companion object {
        private const val PREFIX = "threshold."
        private const val DISABLED = "disabled."
        fun effective(defaults: Map<String, ProductRestockThreshold>, fileValues: Map<String, ProductRestockThreshold>, disabled: Set<String>): Map<String, ProductRestockThreshold> =
            defaults.toMutableMap().apply {
                disabled.forEach { remove(normalize(it)) }
                putAll(fileValues)
            }
        fun normalize(name: String) = name.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
        private fun encode(value: String) = Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray(Charsets.UTF_8))
        private fun decode(value: String) = String(Base64.getUrlDecoder().decode(value), Charsets.UTF_8)
        /** Editable suggestion only; no general unit-based low-stock rule is implied. */
        val SUGGESTED: Map<String, ProductRestockThreshold> = mapOf(
            "cheddar" to ProductRestockThreshold(150.0, "g"),
        )
    }
}
