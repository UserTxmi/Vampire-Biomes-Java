package com.vampirebiomes;

import com.vampirebiomes.content.PortContent;
import com.vampirebiomes.content.entity.VampireHunter;
import com.vampirebiomes.content.ground.ProfaneGround;
import com.vampirebiomes.content.slabs.RockSlabs;
import com.vampirebiomes.gameplay.PortGameplay;
import net.fabricmc.api.ModInitializer;

public final class VampireBiomes implements ModInitializer {
    @Override
    public void onInitialize() {
        PortContent.initialize();
        RockSlabs.initialize();
        ProfaneGround.initialize();
        PortGameplay.initialize();
        VampireHunter.register();
    }
}
