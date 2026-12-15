package ftl.android.app.game

/** Standalone catalogue regression check. Compile alongside Addons.kt or as a friend of the Multiverse module. */
fun main() {
    val legacyHashes = linkedMapOf(
        "oe" to "ecb641351796", "rad" to "d20093ed88be",
        "beam" to "919de2d7fa68", "boon" to "3a2e97887808"
    )
    val ids = legacyHashes.keys.toList() + listOf("trc", "fr")
    val profiles = mutableMapOf<String, Set<String>>()
    for (mask in 0 until (1 shl ids.size)) {
        val selected = ids.filterIndexed { i, _ -> mask and (1 shl i) != 0 }.toSet()
        val key = addonProfileKey(selected)
        val packs = addonPacks(selected)
        val names = packs.map { it.title }
        check(names.toSet().size == packs.size)
        if (selected.all { it in legacyHashes }) {
            val hashes = legacyHashes.filterKeys { it in selected }.values.toMutableList()
            if ("oe" in selected) hashes.add("54ea1be6d8e6")
            check(key == hashes.joinToString("_"))
        }
        val effective = requiredAddons(selected)
        val previous = profiles.put(key, effective)
        check(previous == null || previous == effective)
        if ("fr" in selected) {
            check(names.take(5) == listOf("Fusion", "The Renegade Collection",
                "Forgotten Races assets 1", "Forgotten Races assets 2", "Forgotten Races"))
            check(names.indexOf("Multi-Ship Fix") > names.indexOf("Forgotten Races"))
        } else {
            check("Fusion" !in names && "Multi-Ship Fix" !in names)
        }
        if ("oe" in selected) check(names.last() == "The Outer Expansion compatibility patch")
    }
    check(profiles.size == 48)
}
