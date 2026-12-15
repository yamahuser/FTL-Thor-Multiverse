// Ported from FTL-Hyperspace (GPL-3.0-or-later) 1b05a07 src/game/Gameplay/CustomDrones.cpp.
package mv.xyz.znix.xftl.hs.weapons

import mv.xyz.znix.xftl.crew.AbstractCrew
import mv.xyz.znix.xftl.drones.AbstractIndoorsDrone
import mv.xyz.znix.xftl.game.PlayerShipUI
import mv.xyz.znix.xftl.hs.HS
import mv.xyz.znix.xftl.systems.Drones

object HsDroneControls {
    /** DroneControl::SelectArmament runs this after native powering, including an already-powered drone. */
    fun afterSelect(ui: PlayerShipUI, info: Drones.DroneInfo) {
        if (!HS.active || !HS.cfg().droneSelectHotkeys) return
        val drone = info.instance as? AbstractIndoorsDrone ?: return
        if (!drone.isPowered) return
        val pawn = drone.pawn ?: return // A boarder pod has no selectable body until it lands.
        ui.hsSelectDroneCrew(pawn)
    }
}
