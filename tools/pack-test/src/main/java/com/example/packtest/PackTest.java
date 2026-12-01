package com.example.packtest;

import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;

/** Development-only mod that carries the headless checks. The tests are found through the {@code @GameTestHolder} annotation. */
@Mod(PackTest.MODID)
public final class PackTest {
    public static final String MODID = "packtest";

    public PackTest() {
        NeoForge.EVENT_BUS.addListener(PackFilter::onReload);   // run.py --batch: see PackFilter
    }
}
