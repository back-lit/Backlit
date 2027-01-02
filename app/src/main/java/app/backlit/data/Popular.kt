package app.backlit.data

import kotlinx.serialization.Serializable

/** A game as a store lists it. [appId] is its number on Steam, which also leads to its cover. */
data class StoreGame(val title: String, val year: Int?, val appId: Long?, private val box: String? = null) {
    val coverUrl: String? get() = appId?.let { SteamGame(it).coverUrl } ?: box
}

/** What the tour was told about one game. [gameId] is set when it is in the library already, and [appId] when the user has it on Steam. */
@Serializable
data class Picked(val title: String, val year: Int? = null, val coverUrl: String? = null, val gameId: Long? = null, val appId: Long? = null, val tenths: Int? = null, /** Its page on Steam, for its price and description. The user may play it anywhere. */ val storeId: Long? = null) {
    val key get() = appId?.let { "steam$it" } ?: gameId?.let { "game$it" } ?: "title${plain(title)}"
}

/** Well known games to start a library from. Those that never came to Steam have their box from Wikipedia. */
val popularGames: List<StoreGame> = """
Baldur's Gate 3|2023|1086940
Elden Ring|2022|1245620
The Witcher 3: Wild Hunt|2015|292030
The Legend of Zelda: Breath of the Wild|2017|c/c6/The_Legend_of_Zelda_Breath_of_the_Wild.jpg
Red Dead Redemption 2|2018|1174180
Hades|2020|1145360
Stardew Valley|2016|413150
God of War|2018|1593500
Portal 2|2011|620
Cyberpunk 2077|2020|1091500
Hollow Knight|2017|367520
Super Mario Odyssey|2017|8/8d/Super_Mario_Odyssey.jpg
The Last of Us Part I|2022|1888930
The Elder Scrolls V: Skyrim|2011|489830
Grand Theft Auto V|2013|271590
Balatro|2024|2379780
Outer Wilds|2019|753640
Clair Obscur: Expedition 33|2025|1903340
Celeste|2018|504230
Bloodborne|2015|6/68/Bloodborne_Cover_Wallpaper.jpg
Terraria|2011|105600
Hollow Knight: Silksong|2025|1030300
Marvel's Spider-Man|2018|1817070
Animal Crossing: New Horizons|2020|1/1f/Animal_Crossing_New_Horizons.jpg
Ghost of Tsushima|2020|2215430
Disco Elysium|2019|632470
Sekiro: Shadows Die Twice|2019|814380
The Legend of Zelda: Tears of the Kingdom|2023|f/fb/The_Legend_of_Zelda_Tears_of_the_Kingdom_cover.jpg
Horizon Zero Dawn|2017|1151640
Resident Evil 4|2023|2050650
Persona 5 Royal|2019|1687950
Final Fantasy VII Remake|2020|1462040
Mario Kart 8 Deluxe|2017|b/b5/MarioKart8Boxart.jpg
Dark Souls III|2016|374320
Undertale|2015|391540
Monster Hunter: World|2018|582010
Cuphead|2017|268910
Astro Bot|2024|a/a9/Astro_Bot_cover_art.jpg
Subnautica|2018|264710
Mass Effect Legendary Edition|2021|1328670
Fallout 4|2015|377160
Super Smash Bros. Ultimate|2018|5/50/Super_Smash_Bros._Ultimate.jpg
Resident Evil 2|2019|883710
BioShock Infinite|2013|8870
Slay the Spire|2019|646570
It Takes Two|2021|1426210
Dead Cells|2018|588650
Metroid Dread|2021|f/f7/Metroid_Dread_Banner.png
Half-Life 2|2004|220
Portal|2007|400
Factorio|2020|427520
RimWorld|2018|294100
Split Fiction|2025|2001120
Tunic|2022|553420
Stray|2022|1332010
Control|2019|870780
Persona 4 Golden|2012|1113000
""".trim().lines().map { line -> line.split("|").let { (title, year, id) -> StoreGame(title, year.toInt(), id.toLongOrNull(), id.takeIf { "/" in it }?.let { "https://upload.wikimedia.org/wikipedia/en/$it" }) } }
