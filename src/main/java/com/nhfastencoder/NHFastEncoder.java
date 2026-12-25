package com.nhfastencoder;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;
import com.nhfastencoder.client.ClientSetup;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;

@Mod(NHFastEncoder.ID)
public class NHFastEncoder {

    public static final String ID = "nhfastencoder";
    public static final Logger LOG = LogUtils.getLogger();

    public NHFastEncoder() {
        // Everything happens on the client; on a server the mod does nothing.
        if (FMLEnvironment.dist == Dist.CLIENT) ClientSetup.init();
    }
}
