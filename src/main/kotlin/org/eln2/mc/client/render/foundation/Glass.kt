package org.eln2.mc.client.render.foundation

import com.mojang.blaze3d.vertex.DefaultVertexFormat
import com.mojang.blaze3d.vertex.VertexFormat
import net.minecraft.client.renderer.RenderStateShard
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.texture.TextureAtlas
import org.eln2.mc.ClientOnly

/**
 * Glass that doesn't write depth, so whatever is drawn after it stays visible behind it.
 * */
@ClientOnly
object GlassRenderTypes : RenderStateShard("eln2_glass", { }, { }) {
    /**
     * For glass that is drawn before the water.
     * */
    val BEHIND_WATER: RenderType = create("eln2_glass_behind_water", MAIN_TARGET)

    /**
     * For glass that is drawn after the water.
     * */
    val BEFORE_WATER: RenderType = create("eln2_glass_before_water", TRANSLUCENT_TARGET)

    private fun create(name: String, target: OutputStateShard): RenderType = RenderType.create(
        name,
        DefaultVertexFormat.NEW_ENTITY,
        VertexFormat.Mode.QUADS,
        8192,
        false,
        true,
        RenderType.CompositeState.builder()
            .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_CULL_SHADER)
            .setTextureState(TextureStateShard(TextureAtlas.LOCATION_BLOCKS, false, false))
            .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
            .setLightmapState(LIGHTMAP)
            .setOverlayState(OVERLAY)
            .setWriteMaskState(COLOR_WRITE)
            .setOutputState(target)
            .createCompositeState(false)
    )
}
