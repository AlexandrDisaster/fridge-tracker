package com.alexandrdisaster.fridgetracker.recipes

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.URL
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection

class TheMealDbProvider internal constructor(
    private val fetch: suspend (URL) -> String,
) : RecipeProvider {
    constructor() : this(::fetchMealJson)

    private val detailSlots = Semaphore(4)

    override suspend fun searchByName(name: String): List<Recipe> =
        request("search.php?s", name) { it.recipe() }

    override suspend fun searchByIngredient(ingredient: String): List<RecipeSummary> =
        request("filter.php?i", ingredient) { it.summary() }

    override suspend fun getDetails(id: String): Recipe? = detailSlots.withPermit {
        request("lookup.php?i", id) { it.recipe() }.firstOrNull { it.id == id.trim() }
    }

    private suspend fun <T : Any> request(
        query: String,
        value: String,
        parse: (JSONObject) -> T?,
    ): List<T> {
        if (value.isBlank()) return emptyList()
        return withContext(Dispatchers.IO) {
            val encoded = URLEncoder.encode(value.trim(), "UTF-8").replace("+", "%20")
            val body = fetch(URL("https://www.themealdb.com/api/json/v1/1/$query=$encoded"))
            try {
                val root = JSONObject(body)
                if (root.isNull("meals")) return@withContext emptyList()
                val meals = root.getJSONArray("meals")
                buildList {
                    for (i in 0 until meals.length()) {
                        meals.optJSONObject(i)?.let(parse)?.let { add(it) }
                    }
                }
            } catch (e: JSONException) {
                throw IOException("Invalid TheMealDB response", e)
            }
        }
    }
}

private fun JSONObject.field(key: String): String? =
    (opt(key) as? String)?.trim()?.takeIf { it.isNotEmpty() }

private fun JSONObject.summary(): RecipeSummary? {
    return RecipeSummary(
        field("idMeal") ?: return null,
        field("strMeal") ?: return null,
        field("strMealThumb"),
        field("idMeal"),
    )
}

private fun JSONObject.recipe(): Recipe? {
    val meal = summary() ?: return null
    val ingredients = (1..20).mapNotNull { slot ->
        field("strIngredient$slot")?.let { RecipeIngredient(it, field("strMeasure$slot")) }
    }
    return Recipe(meal.id, meal.name, ingredients, field("strInstructions"), meal.thumbnailUrl,
        field("strCategory"), field("strArea"), field("strSource"), meal.providerId, "TheMealDB")
}

private suspend fun fetchMealJson(url: URL): String {
    val connection = url.openConnection() as HttpsURLConnection
    try {
        connection.connectTimeout = 8_000
        connection.readTimeout = 10_000
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("Accept", "application/json")
        val status = connection.responseCode
        if (status !in 200..299) throw IOException("TheMealDB returned HTTP $status")
        return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    } finally {
        connection.disconnect()
    }
}
