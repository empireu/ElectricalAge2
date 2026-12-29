package org.eln2.mc.common.fluids.foundation

import com.mojang.blaze3d.shaders.FogShape
import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.client.Camera
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.renderer.FogRenderer
import net.minecraft.resources.ResourceLocation
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions
import net.minecraftforge.common.SoundAction
import net.minecraftforge.common.SoundActions
import net.minecraftforge.fluids.FluidType
import org.ageseries.libage.data.ClosedInterval
import org.ageseries.libage.mathematics.geometry.Vector3d
import org.eln2.mc.client.render.foundation.MyColor
import org.eln2.mc.extensions.toVector3f
import org.joml.Vector3f
import java.util.function.Consumer
import kotlin.math.pow

data class BasicForgeFluidTypeClientOptions(
    val stillTexture: ResourceLocation?,
    val flowingTexture: ResourceLocation?,
    val overlayTexture: ResourceLocation?,
    val tintColor: MyColor?,
    val fogColor: Vector3d?,
    val fog: ClosedInterval? = null
)

class BasicForgeFluidType(val clientOptions: BasicForgeFluidTypeClientOptions, properties: Properties) : FluidType(properties) {
    val soundPitch = (WATER_VISCOSITY / viscosity.coerceAtLeast(1))
        .pow(PITCH_EXPONENT)
        .coerceIn(MIN_PITCH, MAX_PITCH)
        .toFloat()

    override fun getSound(action: SoundAction): SoundEvent? {
        val sound = super.getSound(action)

        if (sound != null || isLighterThanAir) {
            return sound
        }

        val isThick = viscosity >= THICK_VISCOSITY

        return when (action) {
            SoundActions.BUCKET_FILL -> if (isThick) {
                SoundEvents.BUCKET_FILL_LAVA
            }
            else {
                SoundEvents.BUCKET_FILL
            }

            SoundActions.BUCKET_EMPTY -> if (isThick) {
                SoundEvents.BUCKET_EMPTY_LAVA
            }
            else {
                SoundEvents.BUCKET_EMPTY
            }

            else -> null
        }
    }

    companion object {
        private const val WATER_VISCOSITY = 1000.0
        private const val THICK_VISCOSITY = 3000
        private const val PITCH_EXPONENT = 0.2
        private const val MIN_PITCH = 0.6
        private const val MAX_PITCH = 1.2
    }

    override fun initializeClient(consumer: Consumer<IClientFluidTypeExtensions>) {
        consumer.accept(object : IClientFluidTypeExtensions {
            override fun getStillTexture() = clientOptions.stillTexture ?: super.getStillTexture()
            override fun getFlowingTexture() = clientOptions.flowingTexture ?: super.getFlowingTexture()
            override fun getOverlayTexture() = clientOptions.overlayTexture ?: super.getOverlayTexture()
            override fun getTintColor() = clientOptions.tintColor?.data ?: super.getTintColor()

            override fun modifyFogColor(
                camera: Camera?,
                partialTick: Float,
                level: ClientLevel?,
                renderDistance: Int,
                darkenWorldAmount: Float,
                fluidFogColor: Vector3f?
            ): Vector3f {
                return clientOptions.fogColor?.toVector3f() ?: super.modifyFogColor(
                    camera,
                    partialTick,
                    level,
                    renderDistance,
                    darkenWorldAmount,
                    fluidFogColor
                )
            }

            override fun modifyFogRender(
                camera: Camera?,
                mode: FogRenderer.FogMode?,
                renderDistance: Float,
                partialTick: Float,
                nearDistance: Float,
                farDistance: Float,
                shape: FogShape?
            ) {
                if(clientOptions.fog != null) {
                    RenderSystem.setShaderFogStart(clientOptions.fog.min.toFloat())
                    RenderSystem.setShaderFogEnd(clientOptions.fog.max.toFloat())
                }
            }
        })
    }
}
