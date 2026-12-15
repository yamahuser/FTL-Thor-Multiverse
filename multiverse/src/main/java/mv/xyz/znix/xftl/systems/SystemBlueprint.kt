package mv.xyz.znix.xftl.systems

import org.jdom2.Element
import mv.xyz.znix.xftl.AbstractSystem
import mv.xyz.znix.xftl.Blueprint
import mv.xyz.znix.xftl.weapons.nativeInt
import mv.xyz.znix.xftl.SystemInfo

class SystemBlueprint(xml: Element) : Blueprint(xml) {
    // THOR-PERSONAL: Hyperspace keys Lua custom systems (<customSystem id>) by the blueprint name. Darkest Desire's
    // dd_corruptor (<type>corruptor</type>) and Lily's Innovations' lily_targeting_core (<type>targeting</type>) give
    // a different <type>, so fall back to the name when only the name is a registered custom system.
    val type: String = (xml.getChildTextTrim("type") ?: "").let { t ->
        val n = xml.getAttributeValue("name") ?: ""
        if (n.isNotEmpty() && n != t && BY_NAME[t] == null && mv.xyz.znix.xftl.hs.systems.HsSystems.info(t) == null &&
            mv.xyz.znix.xftl.hs.systems.HsSystems.info(n) != null) n else t
    }

    // ProcessSystemBlueprint (1.6.9 0x5e5470) keeps the constructor's 0 powers, no upgrade costs and Description's 0 cost
    // for a tag that is not there.
    val startPower: Int = xml.nativeInt("startPower") ?: 0
    val maxPower: Int = xml.nativeInt("maxPower") ?: 0
    private val xmlCost: Int = xml.nativeInt("cost") ?: 0
    override val cost: Int get() = hsCost ?: xmlCost

    val upgradeCost: List<Int> = xml.getChild("upgradeCost")?.getChildren("level")?.map { it.text.toInt() } ?: emptyList()

    val onIconPath = "img/icons/s_${type}_green1.png"
    val roomIconPath: String = "img/icons/s_${type}_overlay.png"
    val roomIconOutlinePath: String = "img/icons/s_${type}_overlay2.png"

    // No idea what the 'locked' flag does.

    // Hyperspace sessions add the temporal system (HsSystems.info is null in vanilla).
    val info: SystemInfo? = BY_NAME[type] ?: mv.xyz.znix.xftl.hs.systems.HsSystems.info(type)

    init {
        if (info == null) {
            // Must be a modded system.
            println("Warning: unimplemented system $type")
        }
    }

    fun createInstance(): AbstractSystem? {
        return info?.create(this)
    }

    companion object {
        /**
         * Padding inside the icon image file, which contains the glow
         */
        const val ICON_GLOW = 19

        val ALL_SYSTEMS = listOf(
            Doors.INFO,
            Engines.INFO,
            Medbay.INFO,
            Oxygen.INFO,
            Piloting.INFO,
            Sensors.INFO,
            Shields.INFO,
            Cloaking.INFO,
            Weapons.INFO,
            Drones.INFO,
            Teleporter.INFO,
            Artillery.INFO,

            // AE-only
            MindControl.INFO,
            Hacking.INFO,
            Clonebay.INFO,
            BackupBattery.INFO
        )

        val BY_NAME = ALL_SYSTEMS.associateBy { it.name }
    }
}
