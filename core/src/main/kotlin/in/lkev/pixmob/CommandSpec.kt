package `in`.lkev.pixmob

/**
 * Commands from JSON-like maps, e.g. `{"type": "setColor", "color": "#FC0000", "profile": 2}`.
 * Times in ms and chance in percent snap to the nearest value the protocol can carry.
 */
object CommandSpec {
    fun fromMap(m: Map<String, Any?>): Command {
        fun int(key: String, default: Int? = null) = (m[key] as Number?)?.toInt() ?: default ?: missing(key)
        fun bool(key: String) = m[key] as Boolean? ?: false
        fun color(key: String = "color", default: Rgb? = null) = (m[key] as String?)?.let(Rgb::hex) ?: default ?: missing(key)
        fun time(key: String, default: Time? = Time.T480) = (m[key] as Number?)?.let { Time.nearest(it.toInt()) } ?: default ?: missing(key)
        fun chance() = (m["chance"] as Number?)?.let { Chance.nearest(it.toInt()) } ?: Chance.P100
        fun profiles() = (m["profiles"] as List<*>? ?: missing("profiles")).map { (it as Number).toInt() }

        val group = int("group", 0)
        val gst = bool("gstEnable")
        return when (val type = m["type"]) {
            "singleColor" -> SingleColor(color(), bool("onStart"), gst)
            "singleColorExt" -> SingleColorExt(
                color(), time("attack"), time("sustain"), time("release"), chance(), group, bool("repeat"), bool("onStart"), gst,
            )
            "twoColors" -> TwoColors(color("first"), color("second"), gst)
            "setConfig" -> profiles().let { (lo, hi) ->
                SetConfig(lo, hi, bool("random"), time("attack"), time("sustain"), time("release"), bool("onStart"), gst)
            }
            "profileColorExt" -> profiles().let { (lo, hi) ->
                ProfileColorExt(lo, hi, bool("random"), time("attack"), time("sustain"), time("release"), chance(), group, bool("onStart"), gst)
            }
            "setColor" -> SetColor(color(), int("profile", 0), bool("background"), bool("skipDisplay"), group, gst)
            "setGroupSel" -> SetGroupSel(int("sel"), color(default = Rgb.BLACK), bool("skipDisplay"), group, gst)
            "setGroupId" -> SetGroupId(int("sel"), int("newId"), color(default = Rgb.BLACK), bool("skipDisplay"), group, gst)
            "setRepeatDelay" -> SetRepeatDelay(time("delay", null), group, gst)
            "setRepeatCount" -> SetRepeatCount(int("count"), group, gst)
            "setGlobalSustain" -> SetGlobalSustain(GlobalSustain.nearest(int("ms")), group, gst)
            "identifyFirmware" -> IdentifyFirmware(int("version"), color(default = Rgb(255, 0, 255)), group, gst)
            "reset" -> Reset(bool("keepGlobals"), group, gst)
            else -> throw IllegalArgumentException("Unknown command type: $type")
        }
    }

    private fun missing(key: String): Nothing = throw IllegalArgumentException("Missing '$key'")
}
