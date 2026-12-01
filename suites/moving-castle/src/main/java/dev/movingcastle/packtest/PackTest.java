package dev.movingcastle.packtest;

import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;

/** Development-only mod that carries the pack's headless checks. The tests are found through {@link PackGameTests}. */
@Mod(PackTest.MODID)
public final class PackTest {
    public static final String MODID = "packtest";

    public PackTest() {
        NeoForge.EVENT_BUS.addListener(PackFilter::onReload);   // run.py --batch: see PackFilter
    }
}
