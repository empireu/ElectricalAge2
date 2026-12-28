package org.eln2.mc.client.guns

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import net.minecraft.client.Minecraft
import net.minecraft.client.model.HumanoidModel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.Sheets
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.HumanoidArm
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.ItemStack
import net.minecraftforge.client.IArmPoseTransformer
import net.minecraftforge.client.extensions.common.IClientItemExtensions
import net.minecraftforge.client.model.data.ModelData
import org.eln2.mc.ClientOnly
import org.eln2.mc.common.content.guns.ElectricGunItem
import org.eln2.mc.common.content.guns.GunAttachmentItem
import org.eln2.mc.common.content.guns.GunAttachments
import org.eln2.mc.common.content.guns.GunItem
import org.eln2.mc.common.content.guns.GunnerReference
import org.eln2.mc.common.content.guns.gunnerReference
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.min

@ClientOnly
class GunItemExtensions(private val gun: GunItem) : IClientItemExtensions {
    override fun getCustomRenderer(): BlockEntityWithoutLevelRenderer = GunItemRenderer.INSTANCE

    override fun getArmPose(
        entityLiving: LivingEntity,
        hand: InteractionHand,
        itemStack: ItemStack
    ): HumanoidModel.ArmPose = if (hand == InteractionHand.MAIN_HAND) {
        SHOOTING_POSE
    }
    else {
        HumanoidModel.ArmPose.ITEM
    }

    override fun applyForgeHandTransform(
        poseStack: PoseStack,
        player: LocalPlayer,
        arm: HumanoidArm,
        itemInHand: ItemStack,
        partialTick: Float,
        equipProcess: Float,
        swingProcess: Float
    ): Boolean {
        if (itemInHand.item !== gun) {
            return false
        }

        val isMainHand = arm == player.mainArm
        val model = GunModels.of(gun)
        val view = GunClient.heldView(partialTick, isMainHand)

        val side = if (arm == HumanoidArm.RIGHT) {
            1.0f
        }
        else {
            -1.0f
        }

        val hip = Vector3f(model.hipPosition).mul(side, 1.0f, 1.0f)
        val position = hip.lerp(model.aimedPosition(itemInHand), view.aim)
        val steadiness = 1.0f - view.aim

        poseStack.translate(position.x, position.y - equipProcess * EQUIP_DROP, position.z)
        poseStack.translate(0.0f, view.lift, view.kickback)
        poseStack.translate(-side * view.lowering * 0.16f, -view.lowering * 0.12f, view.lowering * 0.08f)
        poseStack.mulPose(Axis.YP.rotationDegrees(side * (HIP_YAW * steadiness + view.lowering * 38.0f)))
        poseStack.mulPose(Axis.XP.rotationDegrees(view.pitch - view.lowering * 18.0f))
        poseStack.mulPose(Axis.ZP.rotationDegrees(view.roll))

        val reload = GunEffects.reloadPose(player.gunnerReference)

        poseStack.translate(-side * reload * 0.16f, reload * 0.16f, -reload * 0.24f)
        poseStack.mulPose(Axis.XP.rotationDegrees(reload * 12.0f))
        poseStack.mulPose(Axis.ZP.rotationDegrees(-side * reload * 34.0f))

        return true
    }

    companion object {
        private const val EQUIP_DROP = 0.6f
        private const val HIP_YAW = 2.0f

        private val SHOOTING_POSE = HumanoidModel.ArmPose.create(
            "ELN2_SHOOTING",
            true,
            IArmPoseTransformer { model, entity, arm ->
                val side = if (arm == HumanoidArm.RIGHT) {
                    1.0f
                }
                else {
                    -1.0f
                }

                val trigger = if (arm == HumanoidArm.RIGHT) {
                    model.rightArm
                }
                else {
                    model.leftArm
                }

                val support = if (arm == HumanoidArm.RIGHT) {
                    model.leftArm
                }
                else {
                    model.rightArm
                }

                val gunner = entity.gunnerReference
                val kick = GunEffects.recoilOf(gunner) * 0.35f

                trigger.yRot = -0.1f * side + model.head.yRot
                support.yRot = 0.5f * side + model.head.yRot
                trigger.xRot = -(PI.toFloat() / 2.0f) + model.head.xRot - kick
                support.xRot = -(PI.toFloat() / 2.0f) + model.head.xRot - kick + GunEffects.reloadPose(gunner) * 0.5f
            }
        )
    }
}

@ClientOnly
class GunItemRenderer private constructor() : BlockEntityWithoutLevelRenderer(
    Minecraft.getInstance().blockEntityRenderDispatcher, Minecraft.getInstance().entityModels
) {
    override fun renderByItem(
        pStack: ItemStack,
        pDisplayContext: ItemDisplayContext,
        pPoseStack: PoseStack,
        pBuffer: MultiBufferSource,
        pPackedLight: Int,
        pPackedOverlay: Int
    ) {
        val gunner = holder?.takeIf { isHeld(pDisplayContext) }?.gunnerReference

        drawGun(
            pStack, gunner, pDisplayContext.firstPerson(), pPoseStack, pBuffer, pPackedLight, pPackedOverlay
        )
    }

    /**
     * Draws the gun with its attachments. The parts of the gun only move if it has a [gunner].
     * */
    fun drawGun(
        stack: ItemStack,
        gunner: GunnerReference?,
        isFirstPerson: Boolean,
        poseStack: PoseStack,
        buffer: MultiBufferSource,
        light: Int,
        overlay: Int
    ) {
        val gun = stack.item as? GunItem
            ?: return

        val model = GunModels.of(gun)

        val charge = if (gun is ElectricGunItem) {
            gun.getEnergy(stack) / !gun.storeCapacity
        }
        else {
            0.0
        }

        draw(model.body, poseStack, buffer, light, overlay, 1.0f)

        model.parts.forEach { part ->
            drawPart(model, part, gunner, poseStack, buffer, light, overlay)
        }

        model.lamps.forEachIndexed { index, lamp ->
            if (charge > index.toDouble() / model.lamps.size) {
                draw(lamp, poseStack, buffer, LightTexture.FULL_BRIGHT, overlay, 1.0f)
            }
            else {
                draw(lamp, poseStack, buffer, light, overlay, UNLIT_LAMP)
            }
        }

        GunAttachments.all(stack).forEach { (slot, attachment) ->
            val mount = model.mounts[slot]
                ?: return@forEach

            poseStack.pushPose()
            poseStack.translate((mount.x - 8.0f) / 16.0f, (mount.y - 8.0f) / 16.0f, (mount.z - 8.0f) / 16.0f)

            draw(
                GunModels.of(attachment.item as GunAttachmentItem).model,
                poseStack, buffer, light, overlay, 1.0f
            )

            poseStack.popPose()
        }

        if (gunner != null) {
            (buffer as? MultiBufferSource.BufferSource)?.endBatch(Sheets.cutoutBlockSheet())
            GunEffects.drawHeld(gunner, gun, model, poseStack, buffer, isFirstPerson)
        }
    }

    private fun drawPart(
        gun: GunModel,
        part: MovingGunPart,
        gunner: GunnerReference?,
        poseStack: PoseStack,
        buffer: MultiBufferSource,
        light: Int,
        overlay: Int
    ) {
        val displacement = gunner?.let { GunEffects.findDisplacement(it, part) } ?: 0.0f
        val travel = Vector3f(part.travel).mul(displacement / 16.0f)
        val axisX = gun.muzzle.x / 16.0f
        val axisY = gun.muzzle.y / 16.0f

        poseStack.pushPose()
        poseStack.translate(travel.x + axisX, travel.y + axisY, travel.z)
        poseStack.mulPose(Axis.ZP.rotationDegrees(part.turn * min(displacement * TURN_LEAD, 1.0f)))
        poseStack.translate(-axisX, -axisY, 0.0f)
        draw(part.model, poseStack, buffer, light, overlay, 1.0f)
        poseStack.popPose()
    }

    private fun isHeld(context: ItemDisplayContext) = when (context) {
        ItemDisplayContext.FIRST_PERSON_LEFT_HAND,
        ItemDisplayContext.FIRST_PERSON_RIGHT_HAND,
        ItemDisplayContext.THIRD_PERSON_LEFT_HAND,
        ItemDisplayContext.THIRD_PERSON_RIGHT_HAND -> true
        else -> false
    }

    private fun draw(
        model: PartialModel,
        poseStack: PoseStack,
        buffer: MultiBufferSource,
        light: Int,
        overlay: Int,
        brightness: Float
    ) {
        Minecraft.getInstance().blockRenderer.modelRenderer.renderModel(
            poseStack.last(),
            buffer.getBuffer(Sheets.cutoutBlockSheet()),
            null,
            model.get(),
            brightness, brightness, brightness,
            light,
            overlay,
            ModelData.EMPTY,
            null
        )
    }

    companion object {
        private const val UNLIT_LAMP = 0.3f
        private const val TURN_LEAD = 3.0f

        val INSTANCE by lazy { GunItemRenderer() }

        var holder: LivingEntity? = null
    }
}
