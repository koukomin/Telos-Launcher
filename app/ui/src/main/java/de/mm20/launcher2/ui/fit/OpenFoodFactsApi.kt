package de.mm20.launcher2.ui.fit

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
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
    val energyKcal100g: Float? = 0f,
    @SerialName("proteins_100g")
    val proteins100g: Float? = 0f,
    @SerialName("carbohydrates_100g")
    val carbohydrates100g: Float? = 0f,
    @SerialName("fat_100g")
    val fat100g: Float? = 0f,
    @SerialName("fiber_100g")
    val fiber100g: Float? = 0f,
    @SerialName("sugars_100g")
    val sugars100g: Float? = 0f,
    @SerialName("salt_100g")
    val salt100g: Float? = 0f,
    @SerialName("saturated-fat_100g")
    val satFat100g: Float? = 0f,
    @SerialName("vitamin-a_100g") val vitaminA100g: Float? = 0f,
    @SerialName("vitamin-c_100g") val vitaminC100g: Float? = 0f,
    @SerialName("vitamin-d_100g") val vitaminD100g: Float? = 0f,
    @SerialName("vitamin-e_100g") val vitaminE100g: Float? = 0f,
    @SerialName("vitamin-k_100g") val vitaminK100g: Float? = 0f,
    @SerialName("vitamin-b1_100g") val b1100g: Float? = 0f,
    @SerialName("vitamin-b2_100g") val b2100g: Float? = 0f,
    @SerialName("vitamin-b6_100g") val b6100g: Float? = 0f,
    @SerialName("vitamin-b9_100g") val folate100g: Float? = 0f,
    @SerialName("vitamin-b12_100g") val b12100g: Float? = 0f,
    @SerialName("calcium_100g") val calcium100g: Float? = 0f,
    @SerialName("iron_100g") val iron100g: Float? = 0f,
    @SerialName("magnesium_100g") val magnesium100g: Float? = 0f,
    @SerialName("potassium_100g") val potassium100g: Float? = 0f,
    @SerialName("zinc_100g") val zinc100g: Float? = 0f,
    @SerialName("phosphorus_100g") val phosphorus100g: Float? = 0f,
    @SerialName("sodium_100g") val sodium100g: Float? = 0f,
    @SerialName("cholesterol_100g") val cholesterol100g: Float? = 0f,
)

@Serializable
private data class ProductResponse(val product: FoodProduct? = null)

@Serializable
data class SearchResponse(
    val products: List<FoodProduct> = emptyList()
)

/**
 * INVARIANT: Food search uses the device language on Open Food Facts (localized host, then world),
 * then a small native-language fallback dictionary. Queries are never forced to Greek.
 */
object OpenFoodFactsApi {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val fields = "code,product_name,generic_name,product_name_en,brands,nutriments,serving_size,categories_tags"

    internal val localizedHosts = setOf(
        "ar", "bg", "cs", "da", "de", "el", "es", "et", "fi", "fr", "he", "hi", "hr", "hu",
        "it", "ja", "ko", "lt", "lv", "nl", "pl", "pt", "ro", "ru", "sk", "sl", "sv", "tr",
        "uk", "zh",
    )

    internal fun languageTag(locale: Locale = Locale.getDefault()): String {
        val lang = locale.language.lowercase(Locale.ROOT)
        return if (lang == "in") "id" else lang.take(2)
    }

    internal fun hostFor(language: String): String {
        val lang = language.take(2)
        return if (lang in localizedHosts) "$lang.openfoodfacts.org" else "world.openfoodfacts.org"
    }

    internal fun searchUrl(
        query: String,
        language: String,
        localizedHost: Boolean,
        supplements: Boolean = false,
    ): String {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val host = if (localizedHost) hostFor(language) else "world.openfoodfacts.org"
        val category = if (supplements) {
            "&tagtype_0=categories&tag_contains_0=contains&tag_0=en:dietary-supplements"
        } else {
            ""
        }
        return "https://$host/cgi/search.pl?search_terms=$encoded&search_simple=1&action=process&json=1" +
            "&page_size=24&lc=$language&fields=$fields$category"
    }

    internal fun barcodeUrl(code: String): String =
        "https://world.openfoodfacts.org/api/v2/product/$code.json?fields=$fields"

    /** Maps common food words in several scripts to an English Open Food Facts term. */
    internal fun englishFallback(word: String): String? {
        val lower = word.lowercase(Locale.ROOT)
        val table = listOf(
            listOf("μήλο", "μηλο", "manzana", "pomme", "apfel", "mela", "maçã", "яблоко", "táo") to "apple",
            listOf("γάλα", "γαλα", "leche", "lait", "milch", "latte", "leite", "молоко") to "milk",
            listOf("κοτόπουλο", "κοτοπουλο", "pollo", "poulet", "hähnchen", "chicken", "курица") to "chicken",
            listOf("ψωμί", "ψωμι", "pan", "pain", "brot", "pane", "pão", "хлеб") to "bread",
            listOf("γιαούρτι", "γιαουρτι", "yogur", "yaourt", "joghurt", "yogurt", "йогурт") to "yogurt",
            listOf("τυρί", "τυρι", "queso", "fromage", "käse", "formaggio", "queijo", "сыр") to "cheese",
            listOf("αυγό", "αυγο", "huevo", "œuf", "oeuf", "ei", "uovo", "ovo", "яйцо") to "egg",
            listOf("σαλάτα", "σαλατα", "ensalada", "salade", "salat", "insalata", "салат") to "salad",
            listOf("καφές", "καφες", "café", "cafe", "kaffee", "caffè", "кофе") to "coffee",
            listOf("ρύζι", "ρυζι", "arroz", "riz", "reis", "riso", "рис") to "rice",
            listOf("μακαρόνια", "μακαρονια", "pasta", "pâtes", "nudeln", "паста") to "pasta",
            listOf("κρέας", "κρεας", "carne", "viande", "fleisch", "мясо") to "meat",
            listOf("ψάρι", "ψαρι", "pescado", "poisson", "fisch", "pesce", "peixe", "рыба") to "fish",
            listOf("μέλι", "μελι", "miel", "honig", "miele", "mel", "мёд") to "honey",
            listOf("πατάτα", "πατατα", "patata", "pomme de terre", "kartoffel", "batata", "картофель") to "potato",
            listOf("νερό", "nero", "agua", "eau", "wasser", "acqua", "água", "вода") to "water",
            listOf("μπανάνα", "μπανανα", "plátano", "banane", "banana") to "banana",
            listOf("βιταμίνη", "βιταμινη", "vitamin", "vitamine", "vitamina", "витамин") to "vitamin",
            listOf("ωμέγα", "ωμεγα", "omega") to "omega 3",
            listOf("μαγνήσιο", "μαγνησιο", "magnesium", "magnésium", "magnesio") to "magnesium",
            listOf("πρωτεΐνη σκόνη", "πρωτεινη", "protein powder", "whey", "proteína") to "whey",
            listOf("κρεατίνη", "κρεατινη", "creatine", "creatina") to "creatine",
            listOf("ψευδάργυρος", "zinc", "zink", "zinc") to "zinc",
            listOf("συμπλήρωμα", "συμπληρωμα", "supplement", "complément", "integratore", "suplemento") to "dietary supplement",
        )
        return table.firstOrNull { (words, _) -> words.any { lower.contains(it) } }?.second
    }

    suspend fun search(
        query: String,
        locale: Locale = Locale.getDefault(),
        supplements: Boolean = false,
    ): List<FoodProduct> =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return@withContext emptyList()
            val language = languageTag(locale)
            if (trimmed.length in setOf(8, 12, 13) && trimmed.all { it in '0'..'9' }) {
                return@withContext runCatching { listOfNotNull(fetchBarcode(trimmed)) }.getOrDefault(emptyList())
            }
            searchCatalogs(
                localized = { fetchSearch(trimmed, language, localizedHost = true, supplements = supplements) },
                world = { fetchSearch(trimmed, language, localizedHost = false, supplements = supplements) },
                fallback = {
                    val term = englishFallback(trimmed) ?: if (supplements) "vitamin" else null
                    if (term != null) fetchSearch(term, "en", localizedHost = false, supplements = supplements)
                    else emptyList()
                },
                secondary = { if (!supplements) UsdaFoods.search(trimmed) else emptyList() },
            )
        }

    // INVARIANT: failure of one catalog must not hide results from the other.
    internal suspend fun searchCatalogs(
        localized: suspend () -> List<FoodProduct>,
        world: suspend () -> List<FoodProduct>,
        fallback: suspend () -> List<FoodProduct>,
        secondary: suspend () -> List<FoodProduct>,
    ): List<FoodProduct> {
        suspend fun attempt(search: suspend () -> List<FoodProduct>): List<FoodProduct> {
            currentCoroutineContext().ensureActive()
            val results = try {
                search()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyList()
            }
            currentCoroutineContext().ensureActive()
            return results
        }
        val localResults = attempt(localized)
        val worldResults = if (localResults.isEmpty()) attempt(world) else emptyList()
        val off = localResults.ifEmpty { worldResults }.ifEmpty { attempt(fallback) }
        return (off + attempt(secondary)).distinctBy { it.displayName().lowercase() }
    }

    private fun fetchBarcode(code: String): FoodProduct? {
        val connection = URL(barcodeUrl(code)).openConnection() as HttpURLConnection
        return try {
            configure(connection)
            json.decodeFromString<ProductResponse>(connection.inputStream.bufferedReader().use { it.readText() }).product
        } finally {
            connection.disconnect()
        }
    }

    private fun fetchSearch(
        query: String,
        language: String,
        localizedHost: Boolean,
        supplements: Boolean,
    ): List<FoodProduct> {
        val connection = URL(searchUrl(query, language, localizedHost, supplements)).openConnection() as HttpURLConnection
        return try {
            configure(connection)
            json.decodeFromString<SearchResponse>(connection.inputStream.bufferedReader().use { it.readText() }).products
                .filter { it.displayName().isNotBlank() }
        } finally {
            connection.disconnect()
        }
    }

    private fun configure(connection: HttpURLConnection) {
        connection.connectTimeout = 8_000
        connection.readTimeout = 8_000
        connection.setRequestProperty(
            "User-Agent",
            "TelosLauncher/1.46.44 (https://github.com/koukomin/Telos-Launcher)",
        )
    }
}
