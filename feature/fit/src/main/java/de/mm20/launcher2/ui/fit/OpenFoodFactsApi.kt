package de.mm20.launcher2.ui.fit

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.launch
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

@Serializable
data class FoodProduct(
    val code: String? = null,
    val product_name: String? = null,
    val generic_name: String? = null,
    @SerialName("product_name_en") val productNameEn: String? = null,
    val brands: String? = null,
    val nutriments: Nutriments? = null,
    val serving_size: String? = null,
    val categories_tags: List<String> = emptyList(),
) {
    fun displayName(): String =
        listOf(product_name, generic_name, productNameEn)
            .firstOrNull { !it.isNullOrBlank() }
            .orEmpty()
}

@Serializable
data class Nutriments(
    @SerialName("energy-kcal_100g")
    val energyKcal100g: Float? = null,
    @SerialName("proteins_100g")
    val proteins100g: Float? = null,
    @SerialName("carbohydrates_100g")
    val carbohydrates100g: Float? = null,
    @SerialName("fat_100g")
    val fat100g: Float? = null,
    @SerialName("fiber_100g")
    val fiber100g: Float? = null,
    @SerialName("sugars_100g")
    val sugars100g: Float? = null,
    @SerialName("salt_100g")
    val salt100g: Float? = null,
    @SerialName("saturated-fat_100g")
    val satFat100g: Float? = null,
    @SerialName("vitamin-a_100g") val vitaminA100g: Float? = null,
    @SerialName("vitamin-c_100g") val vitaminC100g: Float? = null,
    @SerialName("vitamin-d_100g") val vitaminD100g: Float? = null,
    @SerialName("vitamin-e_100g") val vitaminE100g: Float? = null,
    @SerialName("vitamin-k_100g") val vitaminK100g: Float? = null,
    @SerialName("vitamin-b1_100g") val b1100g: Float? = null,
    @SerialName("vitamin-b2_100g") val b2100g: Float? = null,
    @SerialName("vitamin-b6_100g") val b6100g: Float? = null,
    @SerialName("vitamin-b9_100g") val folate100g: Float? = null,
    @SerialName("vitamin-b12_100g") val b12100g: Float? = null,
    @SerialName("calcium_100g") val calcium100g: Float? = null,
    @SerialName("iron_100g") val iron100g: Float? = null,
    @SerialName("magnesium_100g") val magnesium100g: Float? = null,
    @SerialName("potassium_100g") val potassium100g: Float? = null,
    @SerialName("zinc_100g") val zinc100g: Float? = null,
    @SerialName("phosphorus_100g") val phosphorus100g: Float? = null,
    @SerialName("sodium_100g") val sodium100g: Float? = null,
    @SerialName("cholesterol_100g") val cholesterol100g: Float? = null,
    @Transient val extra: Map<String, Float> = emptyMap(),
)

internal data class CatalogResult(
    val products: List<FoodProduct> = emptyList(),
    val searching: Boolean = true,
    val failed: Boolean = false,
    val checkedAt: Map<String, Long> = emptyMap(),
)

internal data class FitCatalogBatch(val products: List<FoodProduct>, val checkedAt: Long)

internal class FitCatalogMemoryCache<K>(private val now: () -> Long = System::currentTimeMillis) {
    private val entries = object : LinkedHashMap<K, FitCatalogBatch>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, FitCatalogBatch>?) = size > 64
    }
    suspend fun get(key: K, force: Boolean, request: suspend () -> List<FoodProduct>): FitCatalogBatch {
        if (!force) synchronized(entries) { entries[key] }?.let { return it }
        val result = FitCatalogBatch(request(), now())
        synchronized(entries) {
            // A forced refresh that now finds nothing must not resurrect the
            // stale batch on the next (non-forced) search.
            if (result.products.isNotEmpty()) entries[key] = result else if (force) entries.remove(key)
        }
        return result
    }
}

/** Device-language catalog search. Barcode lookups use the product API directly. */
object OpenFoodFactsApi {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private const val fields = "code,product_name,generic_name,product_name_en,brands,nutriments,serving_size,categories_tags"
    private val languageCode = Regex("[a-z]{2}")
    private val punctuation = Regex("""[\p{Punct}&&[^'-]]""")
    private val offBudget = SearchBudget(8, 60_000)
    private val usdaDailyBudget = SearchBudget(45, 86_400_000)
    private val usdaBudget = SearchBudget(25, 3_600_000)

    private data class CacheKey(val query: String, val language: String, val supplements: Boolean, val usda: Boolean)
    private val cache = FitCatalogMemoryCache<CacheKey>()

    internal fun languageTag(locale: Locale = Locale.getDefault()): String =
        locale.language.lowercase(Locale.ROOT).takeIf { languageCode.matches(it) } ?: "en"

    internal fun searchUrl(query: String, language: String, supplements: Boolean = false): String {
        // Quote user text so a pasted colon or boolean operator cannot turn it into a filter.
        val terms = query.replace(punctuation, " ").trim()
        val expression = if (supplements) "$terms categories:\"en:dietary-supplements\"" else terms
        val langs = if (language == "en") "en" else "$language,en"
        return "https://search.openfoodfacts.org/search?q=${URLEncoder.encode(expression, "UTF-8")}" +
            "&langs=$langs&page_size=18&fields=$fields,product_name_$language"
    }

    internal fun barcodeUrl(code: String, language: String = "en") =
        "https://world.openfoodfacts.org/api/v2/product/$code.json?fields=$fields,product_name_$language"

    /** Maps common food words in several scripts to an English Open Food Facts term. */
    internal fun englishFallback(word: String): String? {
        val lower = FitFoodMatching.normalize(word)
        val table = listOf(
            listOf("μήλο", "μηλο", "manzana", "pomme", "apfel", "mela", "maçã", "яблоко", "táo") to "apple",
            listOf("γάλα", "γαλα", "leche", "lait", "milch", "latte", "leite", "молоко") to "milk",
            listOf("κοτόπουλο", "κοτοπουλο", "pollo", "poulet", "hähnchen", "chicken", "курица") to "chicken",
            listOf("ψωμί", "ψωμι", "pan", "pain", "brot", "pane", "pão", "хлеб") to "bread",
            listOf("γιαούρτι", "γιαουρτι", "yogur", "yaourt", "joghurt", "yogurt", "йогурт") to "yogurt",
            listOf("τυρί", "τυρι", "queso", "fromage", "käse", "formaggio", "queijo", "сыр") to "cheese",
            listOf("αυγό", "αυγο", "αυγα", "huevo", "œuf", "oeuf", "ei", "uovo", "ovo", "яйцо") to "egg",
            listOf("σαλάτα", "σαλατα", "ensalada", "salade", "salat", "insalata", "салат") to "salad",
            listOf("καφές", "καφες", "café", "cafe", "kaffee", "caffè", "кофе") to "coffee",
            listOf("ρύζι", "ρυζι", "arroz", "riz", "reis", "riso", "рис") to "rice",
            listOf("μακαρόνια", "μακαρονια", "pasta", "pâtes", "nudeln", "паста") to "pasta",
            listOf("κρέας", "κρεας", "carne", "viande", "fleisch", "мясо") to "meat",
            listOf("ψάρι", "ψαρι", "pescado", "poisson", "fisch", "pesce", "peixe", "рыба") to "fish",
            listOf("μέλι", "μελι", "miel", "honig", "miele", "mel", "мёд") to "honey",
            listOf("πατάτα", "πατατα", "πατατες", "patata", "pomme de terre", "kartoffel", "batata", "картофель") to "potato",
            listOf("νερό", "νερο", "nero", "agua", "eau", "wasser", "acqua", "água", "вода") to "water",
            listOf("μπανάνα", "μπανανα", "plátano", "banane", "banana") to "banana",
            listOf("βιταμίνη", "βιταμινη", "vitamin", "vitamine", "vitamina", "витамин") to "vitamin",
            listOf("ωμέγα", "ωμεγα", "omega") to "omega 3",
            listOf("μαγνήσιο", "μαγνησιο", "magnesium", "magnésium", "magnesio") to "magnesium",
            listOf("πρωτεΐνη σκόνη", "πρωτεινη", "protein powder", "whey", "proteína") to "whey",
            listOf("κρεατίνη", "κρεατινη", "creatine", "creatina") to "creatine",
            listOf("ψευδάργυρος", "zinc", "zink", "zinc") to "zinc",
            listOf("συμπλήρωμα", "συμπληρωμα", "supplement", "complément", "integratore", "suplemento") to "dietary supplement",
        )
        // Whole-word/phrase matching only: substring matching turned
        // "protein" into egg (via "ei") and "pancake" into bread (via "pan").
        val padded = " $lower "
        return table.firstOrNull { (words, english) ->
            // English terms are also valid whole-word aliases, e.g. "egg white".
            (words + english).any { padded.contains(" ${FitFoodMatching.normalize(it)} ") }
        }?.second
    }

    suspend fun search(query: String, locale: Locale = Locale.getDefault()): List<FoodProduct> =
        matches(query, locale = locale).last().products

    internal fun matches(
        query: String,
        supplements: Boolean = false,
        locale: Locale = Locale.getDefault(),
        forceRefresh: Boolean = false,
    ): Flow<CatalogResult> = channelFlow {
        val term = query.trim()
        val barcode = term.length in setOf(8, 12, 13, 14) && term.all { it in '0'..'9' }
        val providers = if (barcode || supplements) listOf(false) else listOf(false, true)
        val language = languageTag(locale)
        val outcomes = kotlinx.coroutines.channels.Channel<Pair<Boolean, FitCatalogBatch?>>(providers.size)
        providers.forEach { usda ->
            launch {
                val key = CacheKey(term.lowercase(Locale.ROOT), language, supplements, usda)
                val result = try {
                    cache.get(key, forceRefresh) {
                        if (barcode) return@get listOfNotNull(fetchBarcode(term, language))
                        if (usda) {
                            delay(350)
                            usdaBudget.acquire()
                            usdaDailyBudget.acquire()
                            UsdaFoods.search(if (term.any { it.code > 127 }) englishFallback(term) ?: term else term)
                        } else {
                            offBudget.acquire()
                            fetchSearch(term, language, supplements).ifEmpty {
                                val fallback = englishFallback(term)
                                if (fallback != null && !fallback.equals(term, true)) {
                                    offBudget.acquire()
                                    fetchSearch(fallback, "en", supplements)
                                } else emptyList()
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                outcomes.send(usda to result)
            }
        }
        val completed = mutableMapOf<Boolean, FitCatalogBatch?>()
        repeat(providers.size) {
            val (usda, products) = outcomes.receive()
            completed[usda] = products
            send(CatalogResult(
                products = providers.flatMap { completed[it]?.products.orEmpty() }
                    .distinctBy { it.code ?: "${it.displayName()}|${it.brands}" },
                searching = completed.size < providers.size,
                failed = completed.values.any { it == null },
                checkedAt = completed.values.filterNotNull().flatMap { batch ->
                    batch.products.map { FitCatalogCache.productKey(it) to batch.checkedAt }
                }.toMap(),
            ))
        }
    }

    private suspend fun fetchBarcode(code: String, language: String): FoodProduct? =
        readCatalogJson(barcodeUrl(code, language)).let { (json.parseToJsonElement(it) as JsonObject)["product"] }
            ?.let { it as? JsonObject }?.let { decodeProduct(it, language) }

    private suspend fun fetchSearch(query: String, language: String, supplements: Boolean): List<FoodProduct> =
        decodeSearch(readCatalogJson(searchUrl(query, language, supplements)), language)

    internal fun decodeSearch(raw: String, language: String): List<FoodProduct> {
        val root = json.parseToJsonElement(raw) as JsonObject
        val hits = root["hits"] as? JsonArray ?: throw IOException("Incomplete Open Food Facts response")
        if (root["timed_out"]?.jsonPrimitive?.contentOrNull == "true" && hits.isEmpty()) {
            throw IOException("Open Food Facts search timed out")
        }
        return hits.mapNotNull { (it as? JsonObject)?.let { hit -> decodeProduct(hit, language) } }
    }

    private fun decodeProduct(row: JsonObject, language: String): FoodProduct? {
        val brand = row["brands"]
        val localized = (row["product_name_$language"] as? JsonPrimitive)?.contentOrNull
        val nutrients = row["nutriments"] as? JsonObject
        val normalized = JsonObject(row.toMutableMap().apply {
            if (brand !is JsonPrimitive) remove("brands")
            // Catalog rows occasionally carry numbers/arrays where the schema
            // expects text; drop those fields instead of the whole product.
            listOf("code", "product_name", "generic_name", "product_name_en", "serving_size")
                .forEach { if (this[it] !is JsonPrimitive) remove(it) }
            (this["categories_tags"] as? JsonArray)?.let { tags ->
                put("categories_tags", JsonArray(tags.filter { it is JsonPrimitive && it.isString }))
            } ?: remove("categories_tags")
            if (nutrients == null) remove("nutriments") else {
                put("nutriments", JsonObject(nutrients.filterValues {
                    (it as? JsonPrimitive)?.floatOrNull?.isFinite() == true
                }))
            }
        })
        val product = runCatching { json.decodeFromJsonElement(FoodProduct.serializer(), normalized) }.getOrNull()
            ?: return null
        val names = (brand as? JsonArray)?.mapNotNull {
            (it as? JsonPrimitive)?.contentOrNull?.removePrefix("xx:")?.replace('-', ' ')
        }?.joinToString(", ")
        return product.copy(
            product_name = localized?.takeIf(String::isNotBlank) ?: product.product_name,
            brands = product.brands ?: names,
            nutriments = product.nutriments?.copy(extra = FitNutritionFacts.extraOff(nutrients)),
        ).takeIf { it.displayName().isNotBlank() }
    }
}

internal class SearchBudget(private val limit: Int, private val windowMs: Long) {
    private val starts = ArrayDeque<Long>()
    @Synchronized fun acquire() {
        val now = System.nanoTime() / 1_000_000
        while (starts.firstOrNull()?.let { now - it >= windowMs } == true) starts.removeFirst()
        if (starts.size >= limit) throw IOException("Catalog rate limit reached")
        starts.addLast(now)
    }
}

internal suspend fun readCatalogJson(url: String): String = withContext(Dispatchers.IO) {
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 3_500
        connection.readTimeout = 4_500
        connection.setRequestProperty("User-Agent", "TelosLauncher (https://github.com/koukomin/Telos-Launcher)")
        if (connection.responseCode == 404 && "/product/" in url) return@withContext "{}"
        if (connection.responseCode !in 200..299) throw IOException("Catalog request failed: ${connection.responseCode}")
        // A catalog page is small; never buffer an unbounded response body.
        val limit = 4 * 1024 * 1024
        connection.inputStream.use { input ->
            val bytes = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (bytes.size() + count > limit) throw IOException("Catalog response too large")
                bytes.write(buffer, 0, count)
            }
            bytes.toString(Charsets.UTF_8.name())
        }
    } finally {
        connection.disconnect()
    }
}
