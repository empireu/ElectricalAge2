package org.eln2.mc.mixin;

import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import org.eln2.mc.common.content.VillageWorkshops;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.List;

@Mixin(targets = "net.minecraft.world.level.levelgen.structure.pools.JigsawPlacement$Placer")
public abstract class MixinJigsawPlacer {
    @Shadow
    @Final
    private List<? super PoolElementStructurePiece> pieces;

    @ModifyVariable(
        method = "tryPlacingChildren",
        at = @At(value = "INVOKE", target = "Ljava/util/List;iterator()Ljava/util/Iterator;", ordinal = 1),
        ordinal = 0
    )
    private List<StructurePoolElement> arrangeWorkshop(List<StructurePoolElement> candidates) {
        VillageWorkshops.arrangeCandidates(candidates, pieces);

        return candidates;
    }
}
