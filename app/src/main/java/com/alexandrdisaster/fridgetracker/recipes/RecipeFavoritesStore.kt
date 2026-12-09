package com.alexandrdisaster.fridgetracker.recipes

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Base64
import java.util.Properties

/**
 * Offline favourite index: stable provider/id key plus permitted card metadata.
 * Recipe instructions are deliberately not cached by this index.
 */
data class RecipeFavorite(
    val provider: String,
    val id: String,
    val name: String,
    val thumbnailUrl: String? = null,
) {
    init {
        require(provider.isNotBlank() && id.isNotBlank() && name.isNotBlank())
    }

    val key: String get() = "$provider:$id"
}

class RecipeFavoritesStore(private val file: File) {
    @Synchronized
    fun list(): List<RecipeFavorite> {
        if (!file.exists()) return emptyList()
        val values = Properties().apply {
            file.inputStream().use(::load)
        }
        return values.stringPropertyNames().filter { it.startsWith(PREFIX) }.mapNotNull { key ->
            val fields = values.getProperty(key).split('.')
            if (fields.size != 4) return@mapNotNull null
            val decoded = fields.map(::decode)
            RecipeFavorite(decoded[0], decoded[1], decoded[2], decoded[3].ifEmpty { null })
        }.sortedWith(compareBy<RecipeFavorite, String>(String.CASE_INSENSITIVE_ORDER) { it.name }.thenBy { it.key })
    }

    @Synchronized
    fun put(favorite: RecipeFavorite) {
        val properties = read()
        properties.setProperty(propertyKey(favorite), listOf(
            favorite.provider, favorite.id, favorite.name, favorite.thumbnailUrl.orEmpty(),
        ).joinToString(".", transform = ::encode))
        write(properties)
    }

    @Synchronized
    fun remove(provider: String, id: String) {
        val properties = read()
        properties.remove(PREFIX + encode("$provider:$id"))
        write(properties)
    }

    private fun read() = Properties().also { properties ->
        if (file.exists()) file.inputStream().use(properties::load)
    }

    private fun write(properties: Properties) {
        try {
            file.parentFile?.let { Files.createDirectories(it.toPath()) }
            val temp = Files.createTempFile(file.parentFile?.toPath(), "favorites-", ".tmp")
            try {
                Files.newOutputStream(temp).use { properties.store(it, "Fridge Tracker recipe favourites") }
                try {
                    Files.move(temp, file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                    Files.move(temp, file.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
            } finally {
                Files.deleteIfExists(temp)
            }
        } catch (e: Exception) {
            throw IOException("Could not save recipe favourites", e)
        }
    }

    private fun propertyKey(favorite: RecipeFavorite) = PREFIX + encode(favorite.key)
    private fun encode(value: String) = Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray(Charsets.UTF_8))
    private fun decode(value: String) = String(Base64.getUrlDecoder().decode(value), Charsets.UTF_8)

    companion object { private const val PREFIX = "favorite." }
}
