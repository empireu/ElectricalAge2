package org.eln2.mc.gametest.showcase

import net.minecraft.client.CameraType
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.Vec3
import org.ageseries.libage.mathematics.approxEq
import org.eln2.mc.LOG
import org.eln2.mc.common.content.DrillItem
import org.eln2.mc.common.content.DrillMode
import org.eln2.mc.common.content.ScrewdriverItem
import org.eln2.mc.common.content.VariableSpeedMotorCell
import org.eln2.mc.common.content.modules.Eln2InventoryPower
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Tools
import org.eln2.mc.gametest.cellAs

object ToolScenes {
    private const val CONFIG_VALUE = 3.0
    private const val CRACK_STAGE = 6

    private val FIRST_CAMERA = Vec3(2.5, 1.62, 6.5)
    private val FIRST_MOTOR = Vec3(2.5, 0.6, 4.5)
    private val SECOND_CAMERA = Vec3(6.5, 1.62, 6.5)
    private val SECOND_MOTOR = Vec3(6.5, 0.6, 4.5)
    private val SKY = Vec3(6.5, 6.0, 4.5)

    private val DRILL_CAMERA = Vec3(4.5, 1.62, 8.0)
    private val DRILL_TARGET = Vec3(4.5, 0.0, 4.5)

    @Volatile
    private var motors = emptyList<VariableSpeedMotorCell>()

    @Volatile
    private var drilledBlock = BlockPos.ZERO

    @Volatile
    private var crackedBlocks = emptySet<BlockPos>()

    private fun report(name: String, isPassed: Boolean, details: String) {
        val verdict = if (isPassed) "SHOWCASE TOOLS OK" else "SHOWCASE FAILED TOOLS"

        LOG.info("$verdict $name: $details")
    }

    private fun serverPlayer(minecraft: Minecraft): ServerPlayer =
        checkNotNull(minecraft.singleplayerServer).playerList.players.first()

    private fun hold(minecraft: Minecraft, stack: ItemStack) {
        val player = serverPlayer(minecraft)

        player.server.execute {
            player.setItemInHand(InteractionHand.MAIN_HAND, stack)
        }
    }

    private fun sneak(minecraft: Minecraft) {
        minecraft.setScreen(null)
        minecraft.options.keyShift.isDown = true
    }

    private fun sneakAndUse(minecraft: Minecraft) {
        sneak(minecraft)
        KeyMapping.click(minecraft.options.keyUse.key)
    }

    private fun createScrewdriver() = ItemStack(Eln2Tools.SCREWDRIVER.get()).also {
        ScrewdriverItem.setConfigValue(it, CONFIG_VALUE)
    }

    private fun checkMotor(minecraft: Minecraft, index: Int) {
        val setpoint = motors[index].setpoint
        val value = ScrewdriverItem.getConfigValue(serverPlayer(minecraft).mainHandItem)

        val isApplied = (!setpoint).approxEq(CONFIG_VALUE)
        val isKept = value.isPresent && value.unwrap() == CONFIG_VALUE

        report("screwdriver motor $index", isApplied && isKept, "applied $isApplied, value kept $isKept")
    }

    private val SCREWDRIVER = Scene(
        "screwdriver",
        listOf(
            Shot("first", FIRST_CAMERA, FIRST_MOTOR, 20, ::sneak),
            Shot("first_set", FIRST_CAMERA, FIRST_MOTOR, 20, ::sneakAndUse),
            Shot("second", SECOND_CAMERA, SECOND_MOTOR, 20) {
                sneak(it)
                checkMotor(it, 0)
            },
            Shot("second_set", SECOND_CAMERA, SECOND_MOTOR, 20, ::sneakAndUse),
            Shot("sky", SECOND_CAMERA, SKY, 20) {
                sneak(it)
                checkMotor(it, 1)
                hold(it, createScrewdriver())
            },
            Shot("sky_cleared", SECOND_CAMERA, SKY, 20, ::sneakAndUse),
            Shot("drill", SECOND_CAMERA, SECOND_MOTOR, 20) {
                val isCleared = !ScrewdriverItem.getConfigValue(serverPlayer(it).mainHandItem).isPresent

                sneak(it)
                report("screwdriver in the air", isCleared, "value cleared $isCleared")
                hold(it, ItemStack(Eln2Tools.DRILL.get()))
            },
            Shot("drill_switched", SECOND_CAMERA, SECOND_MOTOR, 20, ::sneakAndUse),
            Shot("end", SECOND_CAMERA, SECOND_MOTOR, 5) {
                val stack = serverPlayer(it).mainHandItem
                val mode = (stack.item as DrillItem).getMode(stack)

                it.options.keyShift.isDown = false
                report("drill mode", mode == DrillMode.Single.next(), "one click switched it from Single to $mode")
            }
        )
    ) {
        floor(9, 9)

        motors = listOf(2, 6).map {
            part(it, 4, Eln2Kinetic.VARIABLE_SPEED_MOTOR_PART).cellAs<VariableSpeedMotorCell>()
        }

        player.setGameMode(GameType.SURVIVAL)
        player.setItemInHand(InteractionHand.MAIN_HAND, createScrewdriver())

        return@Scene null
    }

    private fun prospectingShot(
        name: String,
        camera: Vec3,
        target: Vec3,
        item: Item,
        hand: InteractionHand = InteractionHand.MAIN_HAND,
        cameraType: CameraType = CameraType.FIRST_PERSON
    ) = Shot(name, camera, target, 60) { minecraft ->
        val player = serverPlayer(minecraft)

        minecraft.setScreen(null)
        minecraft.options.cameraType = cameraType
        minecraft.options.hideGui = false

        player.server.execute {
            InteractionHand.entries.forEach {
                player.setItemInHand(it, if (it == hand) ItemStack(item) else ItemStack.EMPTY)
            }
        }
    }

    private val COMPASS get() = Eln2Tools.MINERS_COMPASS.get()
    private val DETECTOR get() = Eln2Tools.METAL_DETECTOR.get()

    private val PROSPECTING = Scene(
        "prospecting",
        listOf(
            prospectingShot("compass_ahead", Vec3(7.5, 1.62, 6.5), Vec3(7.5, 0.5, 1.5), COMPASS),
            prospectingShot("compass_right", Vec3(4.5, 1.62, 1.5), Vec3(4.5, 0.5, -4.5), COMPASS),
            prospectingShot("compass_below", Vec3(1.5, 1.62, 7.5), Vec3(1.5, 0.5, 1.5), COMPASS),
            prospectingShot("compass_north", Vec3(1.5, 41.62, 7.5), Vec3(7.5, 41.0, 7.5), COMPASS),
            prospectingShot("detector", Vec3(7.5, 1.62, 5.5), Vec3(7.5, 0.5, 1.5), DETECTOR),
            prospectingShot(
                "detector_off_hand", Vec3(7.5, 1.62, 5.5), Vec3(7.5, 0.5, 1.5), DETECTOR, InteractionHand.OFF_HAND
            ),
            prospectingShot(
                "detector_third_person", Vec3(7.5, 1.62, 5.5), Vec3(7.5, 1.0, 1.5), DETECTOR,
                cameraType = CameraType.THIRD_PERSON_FRONT
            )
        )
    ) {
        floor(9, 9)
        level.setBlockAndUpdate(position(7, 0, 1), Blocks.IRON_ORE.defaultBlockState())
        level.setBlockAndUpdate(position(1, -4, 7), Blocks.DEEPSLATE_IRON_ORE.defaultBlockState())
        level.setBlockAndUpdate(position(1, 39, 7), Blocks.SMOOTH_STONE.defaultBlockState())

        player.setGameMode(GameType.CREATIVE)
        player.inventory.setItem(10, ItemStack(Eln2InventoryPower.VOLTAIC_PILE.get()))

        return@Scene null
    }

    private fun startDrilling(minecraft: Minecraft) {
        minecraft.setScreen(null)
        checkNotNull(minecraft.gameMode).startDestroyBlock(drilledBlock, Direction.UP)
    }

    private fun showCracks(minecraft: Minecraft) {
        val player = checkNotNull(minecraft.player)
        val cracked = DrillItem.findCrackedBlocks(player, drilledBlock, DrillMode.Area3x3).toSet()

        minecraft.setScreen(null)
        checkNotNull(minecraft.level).destroyBlockProgress(player.id, drilledBlock, CRACK_STAGE)

        report(
            "drill cracks",
            cracked == crackedBlocks,
            "missing ${crackedBlocks - cracked}, too many ${cracked - crackedBlocks}"
        )
    }

    private val DRILL_CRACKS = Scene(
        "drill_cracks",
        listOf(
            Shot("before", DRILL_CAMERA, DRILL_TARGET, 20),
            Shot("started", DRILL_CAMERA, DRILL_TARGET, 5, ::startDrilling),
            Shot("cracks", DRILL_CAMERA, DRILL_TARGET, 5, ::showCracks)
        )
    ) {
        floor(9, 9)

        val center = position(4, -1, 4)
        val drill = ItemStack(Eln2Tools.DRILL.get())

        level.setBlockAndUpdate(center.north(), Blocks.BEDROCK.defaultBlockState())
        level.setBlockAndUpdate(center.east(), Blocks.WATER.defaultBlockState())

        drilledBlock = center
        crackedBlocks = BlockPos.betweenClosedStream(center.offset(-1, 0, -1), center.offset(1, 0, 1))
            .map { it.immutable() }
            .filter { it != center && it != center.north() && it != center.east() }
            .toList()
            .toSet()

        (drill.item as DrillItem).setMode(drill, DrillMode.Area3x3)
        player.setGameMode(GameType.SURVIVAL)
        player.setItemInHand(InteractionHand.MAIN_HAND, drill)

        return@Scene null
    }

    val ALL = listOf(SCREWDRIVER, DRILL_CRACKS, PROSPECTING)
}
