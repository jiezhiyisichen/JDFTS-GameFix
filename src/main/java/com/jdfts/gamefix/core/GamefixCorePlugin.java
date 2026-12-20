package com.jdfts.gamefix.core;

import java.util.Map;

import javax.annotation.Nullable;

import net.minecraftforge.fml.relauncher.IFMLLoadingPlugin;

/**
 * Core plugin entry point. Registered through the jar manifest (FMLCorePlugin) or
 * -Dfml.coreMods.load during development.
 *
 * <p>Its only job is to hand FML the class transformer that takes over Forge's
 * splash screen rendering thread.</p>
 */
@IFMLLoadingPlugin.Name("JDFTS-gamefix")
@IFMLLoadingPlugin.MCVersion("1.12.2")
@IFMLLoadingPlugin.TransformerExclusions({ "com.jdfts.gamefix.core." })
public class GamefixCorePlugin implements IFMLLoadingPlugin {

    @Override
    public String[] getASMTransformerClass() {
        return new String[] { "com.jdfts.gamefix.core.SplashTransformer" };
    }

    @Override
    @Nullable
    public String getModContainerClass() {
        return null;
    }

    @Override
    @Nullable
    public String getSetupClass() {
        return null;
    }

    @Override
    public void injectData(Map<String, Object> data) {
    }

    @Override
    @Nullable
    public String getAccessTransformerClass() {
        return null;
    }
}
