package com.vampirebiomes;

import com.vampirebiomes.content.PortContent;
import com.vampirebiomes.gameplay.PortGameplay;
import net.fabricmc.api.ModInitializer;

public final class VampireBiomes implements ModInitializer {
    @Override
    public void onInitialize() {
        PortContent.initialize();
        PortGameplay.initialize();
    }
}
