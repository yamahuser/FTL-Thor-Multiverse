// Ported from FTL-Hyperspace (GPL-3.0-or-later) commit 1b05a07 (lua/modules/hyperspace.i Blueprint::desc,
// Description and TextString members), not from the 1.23.2 tag.
package mv.xyz.znix.xftl.hs.lua

import mv.xyz.znix.xftl.Blueprint
import mv.xyz.znix.xftl.GameText
import mv.xyz.znix.xftl.hs.lua.LuaApi as A
import mv.xyz.znix.xftl.hs.lua.LuaArgs as arg
import mv.xyz.znix.xftl.hs.lua.LuaPush as ret

/** Blueprint::desc (Description) over the engine blueprint's title, short and desc texts. */
class LuaDescription(@JvmField val bp: Any) : LuaTyped { override val luaType get() = A.T_Description }

/**
 * A TextString member of an engine object: data is the text id or the literal text, isLiteral which one; writes
 * replace the engine's text (FTL writes the member in place, so everything reading the blueprint sees it).
 */
class LuaTextRef(private val read: () -> GameText?, private val write: (GameText) -> Unit) : LuaTyped {
    override val luaType get() = A.T_TextString
    val data: String get() = read()?.hsData ?: ""
    val isLiteral: Boolean get() = read()?.hsIsLiteral ?: false
    fun set(data: String, literal: Boolean) = write(if (literal) GameText.literal(data) else GameText.localised(data))
    fun text(): String { val t = read() ?: return ""; return if (t.hsIsLiteral) t.hsData else LuaAdaptersMore.translate(t.hsData) }
}

object LuaDescriptionApi {
    @JvmStatic
    fun asBlueprint(o: Any?): Blueprint? = o as? Blueprint

    fun install() {
        LuaReg.obj(A.A_Blueprint_desc, ObjGet { owner ->
            LuaViews.cached(owner ?: throw LuaError("expected Blueprint"), A.A_Blueprint_desc, ::LuaDescription)
        })
        // Undefined blueprint names return placeholder objects with empty descriptions.
        LuaReg.obj(A.A_Description_title, ObjGet { o ->
            val b = (o as LuaDescription).bp
            val blueprint = asBlueprint(b)
            LuaViews.cached(b, A.A_Description_title) {
                LuaTextRef({ if (blueprint is mv.xyz.znix.xftl.game.ShipBlueprint) blueprint.shipClass else blueprint?.title },
                    { if (blueprint !is mv.xyz.znix.xftl.game.ShipBlueprint) blueprint?.title = it })
            }
        })
        LuaReg.obj(A.A_Description_shortTitle, ObjGet { o ->
            val b = (o as LuaDescription).bp
            val blueprint = asBlueprint(b)
            LuaViews.cached(b, A.A_Description_shortTitle) { LuaTextRef({ blueprint?.short }, { blueprint?.short = it }) }
        })
        LuaReg.obj(A.A_Description_description, ObjGet { o ->
            val b = (o as LuaDescription).bp
            val blueprint = asBlueprint(b)
            LuaViews.cached(b, A.A_Description_description) { LuaTextRef({ blueprint?.desc }, { blueprint?.desc = it }) }
        })
        // TextString members on a LuaTextRef, in front of whatever is registered (LuaStructs chains either way)
        val dg = LuaReg.strGet[A.A_TextString_data]; val ds = LuaReg.strSet[A.A_TextString_data]
        LuaReg.str(A.A_TextString_data, StrGet { o -> if (o is LuaTextRef) o.data else dg?.get(o) ?: throw LuaError("TextString.data") },
            StrSet { o, v -> if (o is LuaTextRef) o.set(v, o.isLiteral) else (ds ?: throw LuaError("TextString.data")).set(o, v) })
        val lg = LuaReg.numGet[A.A_TextString_isLiteral]; val ls = LuaReg.numSet[A.A_TextString_isLiteral]
        LuaReg.num(A.A_TextString_isLiteral, NumGet { o -> if (o is LuaTextRef) (if (o.isLiteral) 1.0 else 0.0) else lg?.get(o) ?: throw LuaError("TextString.isLiteral") },
            NumSet { o, v -> if (o is LuaTextRef) o.set(o.data, v != 0.0) else (ls ?: throw LuaError("TextString.isLiteral")).set(o, v) })
        val structGetText = LuaReg.methods[A.M_TextString_GetText]
        LuaReg.method(A.M_TextString_GetText, LuaMethod { n ->
            val t = arg.obj(1)
            if (t is LuaTextRef) ret.str(t.text()) else (structGetText ?: throw LuaError("TextString::GetText")).call(n)
        })
    }
}
