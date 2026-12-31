package org.eln2.mc.mixin.lithostitched;

import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import org.eln2.mc.common.content.VillageWorkshops;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.List;

@Pseudo
@Mixin(
    targets = "dev.worldgen.lithostitched.worldgen.structure.AlternateJigsawGenerator$StructurePoolGenerator",
    remap = false
)
public abstract class MixinLithostitchedJigsawPlacer {
    @Shadow(remap = false)
    @Final
    private List<? super PoolElementStructurePiece> piecesToPlace;

    @ModifyVariable(
        method = "findValidChildPiece",
        at = @At("HEAD"),
        argsOnly = true,
        ordinal = 0,
        remap = false
    )
    private List<StructurePoolElement> arrangeWorkshop(List<StructurePoolElement> candidates) {
        return VillageWorkshops.arrangedCandidates(candidates, piecesToPlace);
    }
}
