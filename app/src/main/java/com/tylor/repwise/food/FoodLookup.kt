package com.tylor.repwise.food

import com.tylor.repwise.core.FoodNutrition
import com.tylor.repwise.core.correctedQuery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Online food lookup.
 *  - Open Food Facts: free, no key, ~3M+ products worldwide, strongest on packaged barcodes.
 *  - USDA FoodData Central: ~400k US branded foods (barcodes) plus generic foods like "banana".
 *    Works with the shared DEMO_KEY (low rate limit); a free personal key raises it.
 */
class FoodLookup(private val usdaKey: () -> String) {

    /** Barcode -> food. Tries Open Food Facts first, then USDA. Null when neither has it. */
    suspend fun byBarcode(code: String): FoodNutrition? = withContext(Dispatchers.IO) {
        runCatching { offProduct(code) }.getOrNull() ?: runCatching { usdaBarcode(code) }.getOrNull()
    }

    /** [query] is the typed text with any typos fixed; [warning] is set when a database could not be reached. */
    data class Results(val foods: List<FoodNutrition>, val query: String, val warning: String?)

    /**
     * Text search across both databases. USDA's generic foods and prepared dishes are asked first:
     * if nothing matches as typed, a fuzzy retry finds the intended words.
     */
    suspend fun search(query: String): Results = withContext(Dispatchers.IO) {
        coroutineScope {
            var usdaFailed = false
            fun usda(q: String, types: List<String>) =
                runCatching { usdaSearch(q, types) }.onFailure { usdaFailed = true }.getOrDefault(emptyList())

            var generic = usda(query, GENERIC)
            var corrected = query
            if (generic.isEmpty() && !usdaFailed) {
                generic = usda(query.split(' ').filter { it.isNotBlank() }.joinToString(" ") { "$it~" }, GENERIC)
                corrected = correctedQuery(query, generic.map { it.name })
            }
            val branded = async { usda(corrected, BRANDED) }
            // A brand name can look like a typo, so Open Food Facts gets both spellings.
            val off = listOf(query, corrected).distinct().map { q -> async { runCatching { offSearch(q) } } }.map { it.await() }
            val foods = (generic + branded.await() + off.flatMap { it.getOrDefault(emptyList()) })
                .distinctBy { (it.name + it.brand).lowercase() }
            val failed = listOfNotNull("USDA".takeIf { usdaFailed }, "Open Food Facts".takeIf { off.any { r -> r.isFailure } })
            Results(foods, corrected, failed.takeIf { it.isNotEmpty() }?.let { names ->
                "${names.joinToString(" and ")} didn't answer, so results may be missing." +
                    if (usdaFailed && usdaKey() == DEMO_KEY) " A free USDA key (Me tab) avoids the shared limit." else ""
            })
        }
    }

    // ---- Open Food Facts ----

    private val offFields = "code,product_name,brands,nutriments,serving_size,serving_quantity"

    private fun offProduct(code: String): FoodNutrition? {
        val json = get("https://world.openfoodfacts.org/api/v2/product/${enc(code)}?fields=$offFields")
        if (json.optInt("status") != 1) return null
        return offParse(json.getJSONObject("product"), code)
    }

    private fun offSearch(q: String): List<FoodNutrition> {
        val json = get("https://search.openfoodfacts.org/search?q=${enc(q)}&page_size=20&fields=$offFields")
        val arr = json.optJSONArray("hits") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { offParse(arr.getJSONObject(it), null) }
    }

    private fun offParse(p: JSONObject, code: String?): FoodNutrition? {
        val name = p.optString("product_name").trim().ifBlank { return null }
        val n = p.optJSONObject("nutriments") ?: return null
        val kcal = n.optDouble("energy-kcal_100g").takeUnless { it.isNaN() }
            ?: n.optDouble("energy_100g").takeUnless { it.isNaN() }?.div(4.184)
            ?: return null
        return FoodNutrition(
            name = name,
            // The search service returns brands as a list, the product service as comma-separated text.
            brand = (p.optJSONArray("brands")?.optString(0) ?: p.optString("brands").substringBefore(','))
                .removePrefix("xx:").trim().ifBlank { null },
            barcode = code ?: p.optString("code").ifBlank { null },
            kcalPer100g = kcal,
            proteinPer100g = n.optDouble("proteins_100g", 0.0),
            carbsPer100g = n.optDouble("carbohydrates_100g", 0.0),
            fatPer100g = n.optDouble("fat_100g", 0.0),
            servingGrams = p.optDouble("serving_quantity").takeUnless { it.isNaN() || it <= 0 },
            servingLabel = p.optString("serving_size").ifBlank { null },
            source = "Open Food Facts",
        )
    }

    // ---- USDA FoodData Central ----

    private fun usdaSearch(q: String, types: List<String>): List<FoodNutrition> {
        val body = JSONObject().put("query", q).put("pageSize", 25).put("requireAllWords", true).put("dataType", JSONArray(types))
        val json = get("https://api.nal.usda.gov/fdc/v1/foods/search?api_key=${enc(usdaKey())}", body)
        val arr = json.optJSONArray("foods") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { usdaParse(arr.getJSONObject(it)) }
    }

    private fun usdaBarcode(code: String): FoodNutrition? {
        val want = code.trimStart('0')
        return usdaSearch(code, BRANDED).firstOrNull { it.barcode?.trimStart('0') == want }
    }

    private fun usdaParse(f: JSONObject): FoodNutrition? {
        val nutrients = f.optJSONArray("foodNutrients") ?: return null
        val byNumber = (0 until nutrients.length()).associate {
            val o = nutrients.getJSONObject(it); o.optString("nutrientNumber") to o.optDouble("value", 0.0)
        }
        val kcal = byNumber["208"] ?: byNumber["957"] ?: byNumber["958"] ?: return null
        val unit = f.optString("servingSizeUnit").uppercase()
        val serving = f.optDouble("servingSize").takeIf { !it.isNaN() && it > 0 && (unit == "GRM" || unit == "G" || unit == "MLT" || unit == "ML") }
        // Prepared dishes list household measures; the "not specified" one is USDA's typical portion.
        val measures = f.optJSONArray("foodMeasures")?.let { a -> (0 until a.length()).map(a::getJSONObject) }
            .orEmpty().filter { it.optDouble("gramWeight", 0.0) > 0 }
        val typical = measures.firstOrNull { it.optString("disseminationText") == "Quantity not specified" }
        val measure = typical ?: measures.minByOrNull { it.optInt("rank", Int.MAX_VALUE) }
        return FoodNutrition(
            name = f.optString("description").lowercase().replaceFirstChar(Char::uppercase),
            brand = f.optString("brandName").ifBlank { f.optString("brandOwner") }.ifBlank { null },
            barcode = f.optString("gtinUpc").ifBlank { null },
            kcalPer100g = kcal,
            proteinPer100g = byNumber["203"] ?: 0.0,
            carbsPer100g = byNumber["205"] ?: 0.0,
            fatPer100g = byNumber["204"] ?: 0.0,
            servingGrams = serving ?: measure?.optDouble("gramWeight"),
            servingLabel = f.optString("householdServingFullText").ifBlank { null }
                ?: if (typical != null) "1 typical portion" else measure?.optString("disseminationText"),
            source = "USDA",
        )
    }

    // ---- HTTP ----

    private fun get(url: String, body: JSONObject? = null): JSONObject {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 15_000
        conn.setRequestProperty("User-Agent", "RepWise/0.7 (personal Android app)")
        if (body != null) {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
        }
        try {
            if (body != null) conn.outputStream.use { it.write(body.toString().toByteArray()) }
            if (conn.responseCode != 200) error("HTTP ${conn.responseCode}")
            return JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        } finally { conn.disconnect() }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    companion object {
        const val DEMO_KEY = "DEMO_KEY"
        private val GENERIC = listOf("Foundation", "SR Legacy", "Survey (FNDDS)")
        private val BRANDED = listOf("Branded")
    }
}
