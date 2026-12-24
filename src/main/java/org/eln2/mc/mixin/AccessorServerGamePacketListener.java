package org.eln2.mc.mixin;

import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ServerGamePacketListenerImpl.class)
public interface AccessorServerGamePacketListener {
    @Accessor("aboveGroundTickCount")
    int eln2$getAboveGroundTickCount();

    @Accessor("aboveGroundTickCount")
    void eln2$setAboveGroundTickCount(int count);
}
