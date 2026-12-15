package ftl.android.app.game

private val oePack = Pack(
    "The Outer Expansion", "7.1.10", "oe-7.1.10.ftl",
    "ecb641351796ae1dbc5b316c143d84c419605b0269a57b7dee0f1f0687a91336",
    "https://github.com/arcburnergit/FTL-Outer-Expansion/releases/download/v7.1.10/FTL-Outer-Expansion-v7.1.10.ftl", 123737789L
)

private val radPack = Pack(
    "R&D", "1.5.8", "rad-1.5.8.ftl",
    "d20093ed88beec6f39734d92add8f23b75e04cf0d3c48cd292f9db6a70821f44",
    "https://github.com/arcburnergit/RAD-FTL-MV-Addon/releases/download/v1.5.8/RandD-v1.5.8.zip", 21146200L
)

private val beamPack = Pack(
    "Lily's Beam Emporium", "1.6.4", "beam-1.6.4.ftl",
    "919de2d7fa6828b3369d6a8f7c94d501f0222feb798550cd88ad17d459e13107",
    "https://github.com/IonShieldQuad/lilys-beam-emporium/releases/download/v1.6.4/lilys-beam-emporium.ftl", 51071601L
)

private val boonPack = Pack(
    "Judge Boon Selector", "1.10.0", "boon-1.10.0.ftl",
    "3a2e97887808ec631a71d0441d9cd181a89c898090f2ae45c71f20eabaaa5162",
    "https://github.com/benediktwerner/FTL-Multiverse-Judge-Boon-Selector-Mod/releases/download/v1.10.0/Multiverse.Judge.Boon.Selector.ftl", 9213L
)

private val oepatchPack = Pack(
    "The Outer Expansion compatibility patch", "7.1.10", "oepatch-7.1.10.ftl",
    "54ea1be6d8e69467030d624faa873f986bdd07734975a9759fff499bf5e6d1f1",
    "https://github.com/arcburnergit/FTL-Outer-Expansion/releases/download/v7.1.10/FTL-Outer-Expansion-PATCH_AFTER_ALL_OTHER_ADDONS.ftl", 4023L
)

private val fusionPack = Pack(
    "Fusion", "0.1.6", "Fusion-0.1.6.zip",
    "1dbfc5baa7b454af079eb940347c22e7fc56b25c93bd252495eacb130e31a5f9",
    "https://github.com/MV-Fusion-Team/FTL-Multiverse-Fusion/releases/download/v0.1.6/Fusion.zip", 279804L
)

private val trcPack = Pack(
    "The Renegade Collection", "2.6", "Multiverse_-_TRC_2.6.zip",
    "f34c1d7f69dce723e7be3479c0f9d075e2a8858d3947f1aad1f4c330501338e3",
    "https://raw.githubusercontent.com/ftl-mv-translation/trc/82c9ee2325ce7e8cfa53582a8aade4e7d83732c3/Multiverse_-_TRC_2.6.zip", 7536655L
)

private val frPack = Pack(
    "Forgotten Races", "17.0.47", "Forgotten_Races_17.0.47_-_Data.zip",
    "164953db27cfa7e6aceaad0629bdfc6607658e4ee515f34189b685a08b4a71df",
    "https://raw.githubusercontent.com/ftl-mv-translation/forgotten-races/b38c96fe17cdf4f34e56a5f7e11788ac5b2ae7c7/Forgotten_Races_17.0.47_-_Data.zip", 926636L
)

private val fr1Pack = Pack(
    "Forgotten Races assets 1", "17.0.5", "Forgotten_Races_17.0.5_-_Assets.part1.zip",
    "22c97c5ec99a38b5a3ea113156d9f67b3634ed82060db6bec11dce8f52c1ecef",
    "https://raw.githubusercontent.com/ftl-mv-translation/forgotten-races/b38c96fe17cdf4f34e56a5f7e11788ac5b2ae7c7/Forgotten_Races_17.0.5_-_Assets.part1.zip", 96520632L
)

private val fr2Pack = Pack(
    "Forgotten Races assets 2", "17.0.5", "Forgotten_Races_17.0.5_-_Assets.part2.zip",
    "f9985cf04080aa65e4f3337ad3952c040c5991b78dc54ac37fe95290ae24219d",
    "https://raw.githubusercontent.com/ftl-mv-translation/forgotten-races/b38c96fe17cdf4f34e56a5f7e11788ac5b2ae7c7/Forgotten_Races_17.0.5_-_Assets.part2.zip", 91739544L
)

// Forgotten Races enables successive ship encounters. This patch repairs Sylvan and Leah events in that mode.
private val multiShipPack = Pack(
    "Multi-Ship Fix", "1.0", "Multi-Ship-Fix-1.0.zip",
    "f845a7d4aaadfa494946e08046c2a21619ee211dd62641807f6872892ef442ec",
    "https://drive.usercontent.google.com/u/1/uc?id=1AfqPT1IILKynLcDDMWeKh40J_iUnC89n&export=download&confirm=xxx", 3122L
)

internal data class Addon(
    val id: String,
    val main: Pack,
    val description: String,
    val last: Pack? = null,
    val assets: List<Pack> = emptyList(),
    val page: String = main.url.substringBefore("/releases/download/") + "/releases/tag/" +
        main.url.substringAfter("/releases/download/").substringBefore("/")
)

internal val addonCatalog = listOf(
    Addon("trc", trcPack, "Renegade weapons, drones and ships", page = "https://github.com/ftl-mv-translation/trc/tree/82c9ee2325ce7e8cfa53582a8aade4e7d83732c3"),
    Addon("fr", frPack, "Commonwealth ships, crews and sectors. Includes Fusion and requires Renegade.",
        assets = listOf(fr1Pack, fr2Pack), page = "https://github.com/ftl-mv-translation/forgotten-races/tree/b38c96fe17cdf4f34e56a5f7e11788ac5b2ae7c7"),
    Addon("oe", oePack, "New sectors, races and ships", oepatchPack),
    Addon("rad", radPack, "Experimental weapons, drones and ships"),
    Addon("beam", beamPack, "Beam weapons and cruisers"),
    Addon("boon", boonPack, "Choose a previously earned boon at the start of a run"),
    // THOR-PERSONAL
    Addon("mine", Pack("Personal mods", "", "personal/order.txt", "personal", "", 0L), "Your own mods from personal/order.txt", page = "https://github.com/mrmushrooms11/FTLDS")
)

// THOR-PERSONAL: the player's own mods, read from multiverse-551/personal/order.txt (one archive name per line,
// '#' comments, applied in that order after the catalogue add-ons and before their "last" patches).
// The name and size stay part of the legacy save key. The merged-data cache checks the actual files separately.
internal fun personalPacks(dir: java.io.File): List<Pack> {
    val personal = java.io.File(dir, "personal")
    val order = java.io.File(personal, "order.txt")
    if (!order.isFile) return emptyList()
    return order.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        .map { java.io.File(personal, it) }.map { f ->
            val sha = java.security.MessageDigest.getInstance("SHA-256")
                .digest("${f.name}:${f.length()}".toByteArray()).joinToString("") { "%02x".format(it) }
            Pack(f.nameWithoutExtension, "personal", "personal/${f.name}", sha, "", f.length())
        }
}


internal fun requiredAddons(ids: Set<String>): Set<String> =
    if ("fr" in ids) ids + "trc" else ids

internal fun addonPacks(ids: Set<String>, personal: List<Pack> = emptyList()): List<Pack> {
    val selected = requiredAddons(ids)
    val enabled = addonCatalog.filter { it.id in selected }
    return buildList {
        if ("fr" in selected) add(fusionPack)
        for (addon in enabled) {
            if (addon.id == "mine") continue // THOR-PERSONAL: expanded below
            addAll(addon.assets)
            add(addon.main)
        }
        if ("fr" in selected) add(multiShipPack)
        if ("mine" in selected) addAll(personal)
        addAll(enabled.mapNotNull { it.last })
    }
}

internal fun addonProfileKey(addons: List<Pack>): String =
    addons.joinToString("_") { it.sha.take(12) }.let { key ->
        // THOR-PERSONAL: many packs make a directory name past Android's 255-byte limit; hash long keys.
        if (key.length <= 200) key else "h" + java.security.MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray()).joinToString("") { "%02x".format(it) }.take(40)
    }
