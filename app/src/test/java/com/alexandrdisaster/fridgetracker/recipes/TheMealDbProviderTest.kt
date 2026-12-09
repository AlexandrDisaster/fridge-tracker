package com.alexandrdisaster.fridgetracker.recipes

import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TheMealDbProviderTest {
    private fun fixture(name: String) = checkNotNull(javaClass.getResource("/mealdb/$name.json")).readText()

    @Test fun nameSearchEncodesAndParsesNumberedPairs() = runBlocking {
        val provider = TheMealDbProvider {
            assertEquals("https://www.themealdb.com/api/json/v1/1/search.php?s=caf%C3%A9%20%26%20%2B", it.toString())
            fixture("search")
        }
        val meal = provider.searchByName(" café & + ").single()
        assertEquals(Recipe("42", "Bean stew", listOf(RecipeIngredient("Green beans", "2 cups"),
            RecipeIngredient("Salt")), "Simmer.", null, "Side", "French",
            providerId = "42", attribution = "TheMealDB"), meal)
    }

    @Test fun ingredientFilterReturnsSummariesWithoutLookup() = runBlocking {
        val provider = TheMealDbProvider {
            assertEquals("/api/json/v1/1/filter.php?i=green%20beans", it.file)
            fixture("filter")
        }
        assertEquals(RecipeSummary("42", "Bean stew", "https://example.com/42.jpg", providerId = "42"),
            provider.searchByIngredient("green beans").single())
    }

    @Test fun detailsOnlyReturnRequestedId() = runBlocking {
        val provider = TheMealDbProvider {
            assertEquals("/api/json/v1/1/lookup.php", it.path)
            fixture("search")
        }
        assertEquals("42", provider.getDetails("42")?.id)
        assertNull(provider.getDetails("43"))
    }

    @Test fun blankAndMissingResultsAreNotErrors() = runBlocking {
        val blank = TheMealDbProvider { error("No request expected") }
        assertTrue(blank.searchByName(" ").isEmpty())
        assertTrue(blank.searchByIngredient("").isEmpty())
        assertNull(blank.getDetails(""))
        for (body in listOf("{}", """{"meals":null}""", """{"meals":[]}""")) {
            val empty = TheMealDbProvider { body }
            assertTrue(empty.searchByName("stew").isEmpty())
            assertNull(empty.getDetails("42"))
        }
    }

    @Test fun transportAndFormatFailuresAreNotEmptyResults() {
        for (error in listOf(IOException("offline"), SocketTimeoutException("timeout"))) {
            assertThrows(error.javaClass) {
                runBlocking { TheMealDbProvider { throw error }.getDetails("42") }
            }
        }
        for (body in listOf("<html>", """{"meals":false}""")) {
            assertThrows(IOException::class.java) {
                runBlocking { TheMealDbProvider { body }.searchByName("a") }
            }
        }
    }

    @Test fun parsesOriginalSourceLinkWhenProvided() = runBlocking {
        val provider = TheMealDbProvider {
            """{"meals":[{"idMeal":"9","strMeal":"Meal","strSource":"https://example.org/source","strIngredient1":"Rice","strMeasure1":"100 g"}]}"""
        }
        val recipe = provider.getDetails("9")!!
        assertEquals("https://example.org/source", recipe.sourceUrl)
    }

    @Test fun detailRequestsShareFourSlots() = runBlocking {
        val count = AtomicInteger()
        val peak = AtomicInteger()
        val ready = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val provider = TheMealDbProvider {
            val active = count.incrementAndGet()
            peak.accumulateAndGet(active, ::maxOf)
            if (active == 4) ready.complete(Unit)
            try { release.await() } finally { count.decrementAndGet() }
            """{"meals":null}"""
        }
        withTimeout(10_000) {
            val jobs = (1..12).map { async { provider.getDetails(it.toString()) } }
            ready.await()
            release.complete(Unit)
            jobs.awaitAll()
        }
        assertEquals(4, peak.get())
    }
}
