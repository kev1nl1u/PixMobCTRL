package `in`.lkev.pixmob

object Programs {
    private val FACTORY_PROFILES = listOf(
        "#BC0000", "#BC0060", "#6000BC", "#0000BC", "#00BCBC", "#00BC00", "#BCBC00", "#BC6000",
        "#000000", "#000000", "#000000", "#000000", "#000000", "#000000", "#000000", "#BCBCBC",
    )

    /**
     * Sets the background at once: the next effect ends on it. On firmware 0x02 a background set
     * by release 0 shows only from the next effect.
     */
    fun background(color: Rgb, group: Int = 0) = SingleColorExt(color, Time.T0, Time.T0, Time.T0, group = group)

    /** Black background, then an effect that ends on it. */
    fun off(group: Int = 0): List<Command> = listOf(
        background(Rgb.BLACK, group),
        SingleColorExt(Rgb.BLACK, Time.T0, Time.T32, Time.T0, group = group),
    )

    /** As in Coldplay show captures: resent well inside the 3840ms sustain, it keeps [color] on. */
    fun hold(color: Rgb, group: Int = 0, fade: Time = Time.T0) =
        SingleColorExt(color, fade, Time.T3840, Time.T0, group = group)

    /**
     * EEPROM back to the factory values of firmware 0x08 (PALM v2.6r1, VIC v2.3r1 with 24C02),
     * as far as IR can write them: groups, profiles (0xBF channels become 0xBC, IR carries 6 bits),
     * repeat settings, on-start config, loop off.
     */
    fun factoryReset(): List<Command> = buildList {
        add(SetGroupSel(0, skipDisplay = true))
        for (sel in 0..7) add(SetGroupId(sel, 1, skipDisplay = true))
        FACTORY_PROFILES.forEachIndexed { i, hex -> add(SetColor(Rgb.hex(hex), profile = i, skipDisplay = true)) }
        add(SetRepeatDelay(Time.T0))
        add(SetRepeatCount(1))
        add(SetConfig(0, 7, random = true, onStart = true, gstEnable = true))
        add(Reset(keepGlobals = true))
        // last frame with on-start = 0 turns the power-on loop off again
        add(SingleColor(Rgb.BLACK))
    }
}
