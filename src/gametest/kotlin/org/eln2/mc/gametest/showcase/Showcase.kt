package org.eln2.mc.gametest.showcase

import net.minecraft.client.Minecraft
import net.minecraft.client.Screenshot
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.Registries
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.Difficulty
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.GameRules
import net.minecraft.world.level.GameType
import net.minecraft.world.level.LevelSettings
import net.minecraft.world.level.WorldDataConfiguration
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.levelgen.WorldOptions
import net.minecraft.world.level.levelgen.presets.WorldPresets
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.api.distmarker.Dist
import net.minecraftforge.common.util.FakePlayerFactory
import net.minecraftforge.event.TickEvent
import net.minecraftforge.eventbus.api.SubscribeEvent
import net.minecraftforge.fml.common.Mod
import org.eln2.mc.LOG
import org.eln2.mc.MODID
import org.eln2.mc.common.blocks.BlockRegistry
import org.eln2.mc.common.blocks.foundation.MultipartBlockEntity
import org.eln2.mc.common.parts.PartRegistry
import org.eln2.mc.common.parts.foundation.Part
import org.eln2.mc.mathematics.FacingDirection
import java.io.File
import kotlin.math.atan2
import kotlin.math.hypot

class SceneBuilder(val level: ServerLevel, val player: ServerPlayer, var origin: BlockPos) {
    fun position(x: Int, y: Int, z: Int): BlockPos = origin.offset(x, y, z)

    fun floor(sizeX: Int, sizeZ: Int, block: Block = Blocks.SMOOTH_STONE) {
        for (x in 0 until sizeX) {
            for (z in 0 until sizeZ) {
                level.setBlockAndUpdate(position(x, -1, z), block.defaultBlockState())
            }
        }
    }

    fun bigBlock(x: Int, z: Int, item: Item, y: Int = 0, yaw: Float = 180.0f) {
        val position = position(x, y, z)
        val floor = position.below()
        val fakePlayer = FakePlayerFactory.getMinecraft(level)

        fakePlayer.moveTo(position.x + 0.5, position.y + 4.0, position.z + 0.5, yaw, 90.0f)
        fakePlayer.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(item))

        val hit = BlockHitResult(Vec3.atCenterOf(floor).add(0.0, 0.5, 0.0), Direction.UP, floor, false)

        item.useOn(UseOnContext(fakePlayer, InteractionHand.MAIN_HAND, hit))
    }

    fun part(
        x: Int,
        z: Int,
        item: PartRegistry.PartRegistryItem,
        facing: FacingDirection = FacingDirection.NORTH,
        y: Int = 0,
        face: Direction = Direction.UP
    ): Part {
        val position = position(x, y, z)

        if (level.getBlockEntity(position) == null) {
            level.setBlockAndUpdate(position, BlockRegistry.MULTIPART_BLOCK.get().defaultBlockState())
        }

        val multipart = level.getBlockEntity(position) as MultipartBlockEntity

        check(multipart.place(player, position, face, item.part.get(), null, facing)) {
            "Could not place ${item.name} at $x $y $z"
        }

        return checkNotNull(multipart.getPart(face)) {
            "Part ${item.name} is missing after placement"
        }
    }
}

class Shot(
    val name: String,
    val camera: Vec3,
    val target: Vec3,
    val delay: Int,
    val openScreen: ((Minecraft) -> Unit)? = null
)

class Scene(
    val name: String,
    val shots: List<Shot>,
    val usesTerrain: Boolean = false,
    val build: SceneBuilder.() -> (() -> Unit)?
)

@Mod.EventBusSubscriber(modid = MODID, value = [Dist.CLIENT], bus = Mod.EventBusSubscriber.Bus.FORGE)
object Showcase {
    private const val WORLD_NAME = "showcase"
    private const val SCENE_SPACING = 64
    private const val TICKS_AFTER_BUILDING = 10
    private const val FRAMES_PER_SHOT = 2
    private const val MAX_TICKS = 20 * 60 * 5
    private const val EYE_HEIGHT = 1.62
    private const val FIELD_OF_VIEW = 50

    private val selection = System.getProperty("eln2.showcase")
    private val usesTerrain = System.getProperty("eln2.showcaseTerrain") != null

    private enum class State {
        Title,
        Joining,
        Building,
        Shooting,
        Finished
    }

    private var state = State.Title
    private var totalTicks = 0
    private var ticksUntilShot = 0
    private var framesOfShot = 0
    private var sceneIndex = 0
    private var shotIndex = 0

    @Volatile
    private var isBuilt = false

    @Volatile
    private var sceneOrigin = BlockPos.ZERO

    @Volatile
    private var serverUpdate: (() -> Unit)? = null

    private val scenes by lazy {
        val names = selection!!.split(",").toSet()

        ShowcaseScenes.ALL.filter { it.usesTerrain == usesTerrain && ("all" in names || it.name in names) }
    }

    @SubscribeEvent
    @JvmStatic
    fun onServerTick(event: TickEvent.ServerTickEvent) {
        if (selection == null || event.phase != TickEvent.Phase.START) {
            return
        }

        serverUpdate?.invoke()
    }

    @SubscribeEvent
    @JvmStatic
    fun onRenderTick(event: TickEvent.RenderTickEvent) {
        if (selection != null && event.phase == TickEvent.Phase.END) {
            framesOfShot++
        }
    }

    @SubscribeEvent
    @JvmStatic
    fun onClientTick(event: TickEvent.ClientTickEvent) {
        if (selection == null || event.phase != TickEvent.Phase.END || state == State.Finished) {
            return
        }

        val minecraft = Minecraft.getInstance()

        try {
            tick(minecraft)
        } catch (error: Throwable) {
            LOG.error("SHOWCASE FAILED", error)
            finish(minecraft)
        }
    }

    private fun tick(minecraft: Minecraft) {
        totalTicks++

        if (totalTicks > MAX_TICKS) {
            error("Timed out in $state")
        }

        when (state) {
            State.Title -> {
                if (minecraft.screen is TitleScreen && minecraft.overlay == null) {
                    requireOwnDirectory(minecraft)
                    createWorld(minecraft)
                    state = State.Joining
                }
            }

            State.Joining -> {
                if (minecraft.level != null && minecraft.player != null && minecraft.screen == null) {
                    minecraft.options.hideGui = true
                    minecraft.options.fov().set(FIELD_OF_VIEW)
                    beginScene(minecraft)
                }
            }

            State.Building -> {
                if (isBuilt && ticksUntilShot-- <= 0) {
                    beginShot(minecraft)
                }
            }

            State.Shooting -> {
                if (ticksUntilShot-- <= 0 && framesOfShot >= FRAMES_PER_SHOT) {
                    takeShot(minecraft)
                }
            }

            State.Finished -> { }
        }
    }

    private fun requireOwnDirectory(minecraft: Minecraft) {
        val expected = File(System.getProperty("eln2.showcaseDirectory") ?: error("No showcase directory is set"))

        check(minecraft.gameDirectory.canonicalFile == expected.canonicalFile) {
            "The game runs in ${minecraft.gameDirectory.canonicalPath} instead of ${expected.canonicalPath}"
        }
    }

    private fun createWorld(minecraft: Minecraft) {
        val settings = LevelSettings(
            WORLD_NAME,
            GameType.SPECTATOR,
            false,
            Difficulty.PEACEFUL,
            true,
            GameRules(),
            WorldDataConfiguration.DEFAULT
        )

        val preset = if (usesTerrain) {
            WorldPresets.NORMAL
        }
        else {
            WorldPresets.FLAT
        }

        minecraft.createWorldOpenFlows().createFreshLevel(WORLD_NAME, settings, WorldOptions(0L, usesTerrain, false)) {
            it.registryOrThrow(Registries.WORLD_PRESET)
                .getHolderOrThrow(preset)
                .value()
                .createWorldDimensions()
        }
    }

    private fun beginScene(minecraft: Minecraft) {
        if (sceneIndex >= scenes.size) {
            LOG.info("SHOWCASE COMPLETE")
            finish(minecraft)
            return
        }

        val scene = scenes[sceneIndex]
        val server = checkNotNull(minecraft.singleplayerServer)
        val playerId = minecraft.player!!.uuid

        sceneOrigin = BlockPos(sceneIndex * SCENE_SPACING, -60, 0)
        minecraft.setScreen(null)
        ticksUntilShot = TICKS_AFTER_BUILDING
        state = State.Building
        isBuilt = false
        shotIndex = 0
        serverUpdate = null

        server.execute {
            try {
                val player = checkNotNull(server.playerList.getPlayer(playerId))
                val level = player.serverLevel()

                player.setGameMode(GameType.SPECTATOR)
                level.gameRules.getRule(GameRules.RULE_DAYLIGHT).set(false, server)
                level.gameRules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server)
                level.dayTime = 4000L

                aim(player, sceneOrigin, scene.shots.first())

                val builder = SceneBuilder(level, player, sceneOrigin)
                serverUpdate = scene.build(builder)
                sceneOrigin = builder.origin
            } catch (error: Throwable) {
                LOG.error("SHOWCASE SCENE FAILED: ${scene.name}", error)
            }

            isBuilt = true
        }
    }

    private fun aim(player: ServerPlayer, origin: BlockPos, shot: Shot) {
        if (player.isPassenger) {
            return
        }

        val camera = Vec3.atLowerCornerOf(origin).add(shot.camera)
        val direction = Vec3.atLowerCornerOf(origin).add(shot.target).subtract(camera)
        val yaw = Math.toDegrees(-atan2(direction.x, direction.z)).toFloat()
        val pitch = Math.toDegrees(-atan2(direction.y, hypot(direction.x, direction.z))).toFloat()

        player.teleportTo(player.serverLevel(), camera.x, camera.y - EYE_HEIGHT, camera.z, yaw, pitch)
    }

    private fun beginShot(minecraft: Minecraft) {
        val scene = scenes[sceneIndex]

        if (shotIndex >= scene.shots.size) {
            sceneIndex++
            beginScene(minecraft)
            return
        }

        val shot = scene.shots[shotIndex]
        val origin = sceneOrigin
        val server = checkNotNull(minecraft.singleplayerServer)
        val playerId = minecraft.player!!.uuid

        server.execute {
            aim(checkNotNull(server.playerList.getPlayer(playerId)), origin, shot)
        }

        if (shot.openScreen == null) {
            minecraft.setScreen(null)
        }
        else {
            shot.openScreen.invoke(minecraft)
        }

        ticksUntilShot = shot.delay
        framesOfShot = 0
        state = State.Shooting
    }

    private fun takeShot(minecraft: Minecraft) {
        val scene = scenes[sceneIndex]
        val shot = scene.shots[shotIndex]

        Screenshot.grab(minecraft.gameDirectory, "${scene.name}_${shot.name}.png", minecraft.mainRenderTarget) {
            LOG.info("SHOWCASE SHOT ${scene.name}_${shot.name}: ${it.string}")
        }

        shotIndex++
        beginShot(minecraft)
    }

    private fun finish(minecraft: Minecraft) {
        state = State.Finished
        serverUpdate = null
        minecraft.stop()
    }
}
