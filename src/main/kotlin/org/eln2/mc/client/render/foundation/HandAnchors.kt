package org.eln2.mc.client.render.foundation

import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.Minecraft
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.HumanoidArm
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.ItemStack
import net.minecraftforge.client.ForgeHooksClient
import org.eln2.mc.ClientOnly
import org.eln2.mc.client.dynamicLight.DynamicLightManager
import org.eln2.mc.client.guns.GunModels
import org.eln2.mc.common.content.FlashlightItem
import org.eln2.mc.common.content.guns.GunItem
import org.joml.Vector3f

enum class HandAnchor {
    Light,
    Muzzle
}

@ClientOnly
object HandAnchors {
    private const val MAXIMUM_ANCHOR_AGE_FRAMES = 2L
    private const val PRUNE_THRESHOLD = 64

    private data class AnchorKey(val entityId: Int, val hand: InteractionHand, val anchor: HandAnchor)

    private class CapturedAnchor(val viewPosition: Vector3f, val isFirstPerson: Boolean, val frameIndex: Long)

    private val anchors = HashMap<AnchorKey, CapturedAnchor>()

    private fun modelPosition(stack: ItemStack, anchor: HandAnchor): Vector3f? = when (val item = stack.item) {
        is FlashlightItem -> FlashlightItem.LENS_POSITION.takeIf { anchor == HandAnchor.Light }
        is GunItem -> GunModels.of(item).anchorPosition(stack, anchor)
        else -> null
    }

    fun capture(
        entity: LivingEntity,
        stack: ItemStack,
        context: ItemDisplayContext,
        leftHand: Boolean,
        poseStack: PoseStack,
    ) {
        if (stack.item !is FlashlightItem && stack.item !is GunItem) {
            return
        }

        val isThirdPersonHand = context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND ||
            context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND

        if (!context.firstPerson() && !(isThirdPersonHand && DynamicLightManager.isRenderingLevelEntities)) {
            return
        }

        val modelSeed = entity.id + context.ordinal
        val model = Minecraft.getInstance().itemRenderer.getModel(stack, entity.level(), entity, modelSeed)
        val transform = PoseStack()
        transform.mulPoseMatrix(poseStack.last().pose())
        ForgeHooksClient.handleCameraTransforms(transform, model, context, leftHand)
        transform.translate(-0.5f, -0.5f, -0.5f)

        val arm = if (leftHand) {
            HumanoidArm.LEFT
        }
        else {
            HumanoidArm.RIGHT
        }

        val hand = if (arm == entity.mainArm) {
            InteractionHand.MAIN_HAND
        }
        else {
            InteractionHand.OFF_HAND
        }

        if (anchors.size > PRUNE_THRESHOLD) {
            anchors.values.removeIf { isStale(it) }
        }

        for (anchor in HandAnchor.entries) {
            val position = modelPosition(stack, anchor)
                ?: continue

            anchors[AnchorKey(entity.id, hand, anchor)] = CapturedAnchor(
                transform.last().pose().transformPosition(Vector3f(position)),
                context.firstPerson(),
                DynamicLightManager.frameIndex
            )
        }
    }

    fun cameraRelativePosition(
        entity: Entity,
        hand: InteractionHand,
        anchor: HandAnchor,
        firstPersonScale: Float = 1.0f
    ): Vector3f? {
        val captured = anchors[AnchorKey(entity.id, hand, anchor)]
            ?: return null

        if (isStale(captured)) {
            return null
        }

        val position = Vector3f(captured.viewPosition)

        if (captured.isFirstPerson) {
            position.mul(firstPersonScale, firstPersonScale, 1.0f)
        }

        return DynamicLightManager.cameraRelativeFromView(position)
    }

    fun clear() {
        anchors.clear()
    }

    private fun isStale(anchor: CapturedAnchor) =
        DynamicLightManager.frameIndex - anchor.frameIndex > MAXIMUM_ANCHOR_AGE_FRAMES
}
