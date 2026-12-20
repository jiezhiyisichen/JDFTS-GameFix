package com.jdfts.gamefix;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;

/**
 * Regular mod entry. The splash screen itself is installed much earlier, by the
 * core plugin (see the jar manifest FMLCorePlugin entry), so this class only
 * carries the mod identity that shows up in the mod list.
 */
@Mod(
        modid = JDFTSGamefix.MODID,
        name = JDFTSGamefix.NAME,
        version = JDFTSGamefix.VERSION,
        clientSideOnly = true,
        acceptableRemoteVersions = "*",
        acceptedMinecraftVersions = "[1.12.2]")
public class JDFTSGamefix {

    public static final String MODID = "jdftsgamefix";
    public static final String NAME = "JDFTS-gamefix";
    public static final String VERSION = "1.0.0";

    private static final Logger LOG = LogManager.getLogger("JDFTS-gamefix");

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        LOG.info("[JDFTS] {} {} loaded, splash screen provided by the core plugin", NAME, VERSION);
    }
}
