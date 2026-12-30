package app.backlit.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/** What PC games cost in other shops than Steam, from IsThereAnyDeal. Needs the user's free key. */
class Deals(private val baseUrl: String = "https://api.isthereanydeal.com") {
    @Serializable private data class Found(val found: Boolean = false, val game: Known? = null) { @Serializable data class Known(val id: String = "") }
    @Serializable private data class Sold(val id: String = "", val deals: List<Offer> = emptyList())
    @Serializable private data class Offer(val shop: Shop = Shop(), val price: Amount = Amount(), val regular: Amount = Amount(), val url: String = "")
    @Serializable private data class Shop(val name: String = "")
    @Serializable private data class Amount(val amountInt: Int = 0, val currency: String = "")

    /** The number IsThereAnyDeal gives a game, by its Steam number or else its exact title. Null when it knows none. */
    suspend fun find(appId: Long?, title: String, key: String): String? =
        parse<Found>(lookup("$baseUrl/games/lookup/v1?key=${key.trim().encoded()}&" + if (appId != null) "appid=$appId" else "title=${title.trim().encoded()}")).let { it.game?.id?.takeIf { id -> it.found && id.isNotEmpty() } }

    /** The lowest price today of each of these games in the shops that serve [country]. */
    suspend fun best(ids: List<String>, country: String, key: String): Map<String, StorePrice> = ids.chunked(100).flatMap { some ->
        val ask = some.joinToString(",", "[", "]") { "\"$it\"" }
        val (status, body) = withContext(Dispatchers.IO) { http("$baseUrl/games/prices/v3?key=${key.trim().encoded()}&country=${country.uppercase().encoded()}", mapOf("Content-Type" to "application/json"), ask) }
        if (status != 200) throw LookupException(refused = status == 401 || status == 403)
        parse<List<Sold>>(body).mapNotNull { sold ->
            sold.deals.filter { it.price.currency.isNotEmpty() }.minByOrNull { it.price.amountInt }?.let { offer ->
                sold.id to StorePrice(
                    offer.price.amountInt, maxOf(offer.price.amountInt, offer.regular.amountInt), offer.price.currency, offer.shop.name.takeIf { it != "Steam" }.orEmpty(),
                    offer.url.takeIf { it.startsWith("https://") && offer.shop.name != "Steam" },
                )
            }
        }
    }.toMap()

    /** Throws when the key is refused or there is no connection. */
    suspend fun check(key: String) { find(220, "Half-Life 2", key) }
}
