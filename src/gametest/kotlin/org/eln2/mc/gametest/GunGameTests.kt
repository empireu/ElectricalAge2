package org.eln2.mc.gametest

import io.netty.buffer.Unpooled
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.SlotAccess
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.entity.animal.IronGolem
import net.minecraft.world.entity.monster.Zombie
import net.minecraft.world.inventory.ClickAction
import net.minecraft.world.inventory.ClickType
import net.minecraft.world.inventory.ContainerLevelAccess
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.MinecraftForge
import net.minecraftforge.event.level.BlockEvent
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.*
import org.eln2.mc.MODID
import org.eln2.mc.common.content.ChargedItem
import org.eln2.mc.common.content.PlayerPowerManager
import org.eln2.mc.common.content.guns.ArmorMaterial
import org.eln2.mc.common.content.guns.ArmorPlate
import org.eln2.mc.common.content.guns.AttachmentSlot
import org.eln2.mc.common.content.guns.BallisticFlight
import org.eln2.mc.common.content.guns.BallisticTestTargetBlockEntity
import org.eln2.mc.common.content.guns.CartridgeItem
import org.eln2.mc.common.content.guns.ElectricGunItem
import org.eln2.mc.common.content.guns.GunAccuracyState
import org.eln2.mc.common.content.guns.GunAttachments
import org.eln2.mc.common.content.guns.GunImpactMessage
import org.eln2.mc.common.content.guns.GunProjectiles
import org.eln2.mc.common.content.guns.GunShooters
import org.eln2.mc.common.content.guns.GunShot
import org.eln2.mc.common.content.guns.GunTableMenu
import org.eln2.mc.common.content.guns.Gunner
import org.eln2.mc.common.content.guns.ImpactKind
import org.eln2.mc.common.content.guns.PlatePocket
import org.eln2.mc.common.content.guns.PlayerGunner
import org.eln2.mc.common.content.guns.ShooterMotion
import org.eln2.mc.common.content.guns.ShotResult
import org.eln2.mc.common.content.guns.StrikeOutcome
import org.eln2.mc.common.content.guns.SurfaceStrike
import org.eln2.mc.common.content.guns.plateHits
import org.eln2.mc.common.content.modules.Eln2Firearms
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2InventoryPower
import org.eln2.mc.common.content.modules.Eln2Tools
import java.util.function.Consumer
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object GunGameTests {
    private const val LANE = 8
    private const val ROUNDS = 8
    private const val BACKSTOP_HEIGHT = 6
    private const val FREE_HEIGHT = 300.0
    private const val UNLOADED = 160_000.0
    private val COILGUN get() = Eln2Tools.COILGUN.get()
    private val RAILGUN get() = Eln2Tools.RAILGUN.get()
    private val OPTIONS get() = Eln2Tools.COILGUN_OPTIONS
    private val ELECTRIC_OPTIONS get() = Eln2Tools.ELECTRIC_COILGUN_OPTIONS
    private val POWER_CELL get() = Eln2InventoryPower.LITHIUM_COBALT_POWER_CELL.get()
    private val CARRIER get() = Eln2Tools.PLATE_CARRIER.get()
    private val NORTH = Vec3(0.0, 0.0, -1.0)
    private const val FACING_SHOOTER = 0.0f
    private const val FACING_AWAY = 180.0f
    private const val FACING_ASIDE = 90.0f

    private fun GameTestHelper.placeShooter(gun: ElectricGunItem, energy: Double): ServerPlayer {
        for (x in LANE - 1..LANE + 1) {
            for (z in 0..15) {
                setBlock(arenaPosition(x, z).below(), Blocks.STONE)
            }
        }

        buildBackstop()

        val player = placeServerPlayer(arenaPosition(LANE, 14))
        val stack = ItemStack(gun)

        gun.setEnergy(stack, energy)
        player.setGameMode(GameType.SURVIVAL)
        player.setItemInHand(InteractionHand.MAIN_HAND, stack)
        player.inventory.setItem(9, ItemStack(gun.electric.ammunition.get(), ROUNDS))
        player.xRot = 0.0f
        player.yRot = 180.0f
        player.yHeadRot = 180.0f
        player.setOnGround(true)

        return player
    }

    private fun GameTestHelper.buildBackstop() {
        for (x in 0..15) {
            for (y in 0..BACKSTOP_HEIGHT) {
                setBlock(arenaPosition(x, 0).above(y), Blocks.BARRIER)
            }
        }
    }

    private fun GameTestHelper.placeGolem(z: Int): IronGolem =
        spawnWithNoFreeWill(EntityType.IRON_GOLEM, arenaPosition(LANE, z))

    private fun ServerPlayer.shoot() = GunShooters.fire(this, NORTH, 0.0)

    private val ServerPlayer.energy get() = (mainHandItem.item as ElectricGunItem).getEnergy(mainHandItem)

    private val ServerPlayer.rounds
        get() = inventory.countItem((mainHandItem.item as ElectricGunItem).electric.ammunition.get())

    private val IronGolem.damageTaken get() = (maxHealth - health).toDouble()

    private fun motion(speed: Double = 0.0, aim: Double = 0.0, isCrouching: Boolean = false) =
        ShooterMotion(speed, 0.0, false, isCrouching, aim, 0.0)

    private fun settle(motion: ShooterMotion, seconds: Double = 20.0) = GunAccuracyState().also {
        repeat((seconds / 0.05).toInt()) { _ ->
            it.update(OPTIONS.accuracy, motion, 0.05)
        }
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun slugsFlyFlatBeforeTheyDrop(helper: GameTestHelper) {
        val ballistics = ELECTRIC_OPTIONS.ballistics
        val flight = BallisticFlight(ballistics, Vec3.ZERO, NORTH.scale(!ballistics.muzzleSpeed))

        while (flight.distance < 40.0) {
            flight.advance(0.01)
        }

        checkClose(0.0, flight.position.y, 0.02, "Drop after 40 blocks")

        while (flight.distance < 100.0) {
            flight.advance(0.01)
        }

        checkThat(flight.position.y < -1.0 && flight.position.y > -4.0) {
            "The slug is at ${flight.position} after 100 blocks"
        }

        checkThat(flight.energyFactor > 0.5 && flight.energyFactor < 0.8) {
            "The slug has ${flight.energyFactor} of its energy after 100 blocks"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun bulletsDoNotLoadTerrain(helper: GameTestHelper) {
        val shooter = PlayerGunner(helper.placeShooter(COILGUN, 0.0))
        val shot = GunShot(Eln2Firearms.SNIPER_RIFLE.get(), Eln2Firearms.HEAVY_CARTRIDGE.get())

        for (direction in Direction.Plane.HORIZONTAL) {
            val flight = Vec3.atLowerCornerOf(direction.normal)
            val border = Vec3(UNLOADED, FREE_HEIGHT, UNLOADED).add(8.0, 0.0, 8.0).add(flight.scale(6.0))

            val gunner = object : Gunner by shooter {
                override val origin = border
            }

            checkThat(GunProjectiles.launch(gunner, shot, flight).isFinished) {
                "The bullet flies $direction through terrain that is not loaded"
            }
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun spreadDependsOnTheShooter(helper: GameTestHelper) {
        val options = OPTIONS.accuracy
        val hip = settle(motion()).spread(options, 0.0)
        val aimed = settle(motion(aim = 1.0)).spread(options, 0.0)
        val crouching = settle(motion(isCrouching = true)).spread(options, 0.0)
        val running = settle(motion(speed = 5.6))

        checkClose(options.hipSpread, hip, 0.01, "Spread from the hip")
        checkClose(options.aimedSpread, aimed, 0.01, "Spread through the sights")
        checkClose(options.hipSpread * options.crouchingFactor, crouching, 0.01, "Spread while crouching")

        checkThat(running.spread(options, 0.0) > 2.0 * hip) {
            "Running only widens the spread to ${running.spread(options, 0.0)} degrees"
        }

        checkClose(GunAccuracyState.MAXIMUM_HEART_RATE, running.heartRate, 2.0, "Heart rate while running")

        checkThat(settle(motion()).spread(options, 1.0) > 1.9 * hip) {
            "A heartbeat does not widen the spread"
        }

        val shot = settle(motion())

        shot.addShot(options)

        checkClose(hip + options.shotSpread, shot.spread(options, 0.0), 0.05, "Spread right after a shot")

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun heartbeatsWidenTheCircleAgainAndAgain(helper: GameTestHelper) {
        val state = settle(motion(), 1.0)
        var beats = 0
        var wasHigh = false
        var lowest = 1.0

        repeat(200) {
            state.update(OPTIONS.accuracy, motion(), 0.05)
            lowest = minOf(lowest, state.pulse)

            val isHigh = state.pulse > 0.6

            if (isHigh && !wasHigh) {
                beats++
            }

            wasHigh = isHigh
        }

        checkThat(beats in 10..11 && lowest < 0.05) {
            "$beats heartbeats in 10 seconds, the circle only shrinks to $lowest"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun shotsStayInsideTheCircle(helper: GameTestHelper) {
        val random = Random(5)
        val spread = 3.0

        listOf(NORTH, Vec3(0.0, 1.0, 0.0), Vec3(1.0, -2.0, 0.5).normalize()).forEach { direction ->
            val angles = List(2000) {
                val shot = GunAccuracyState.scatter(direction, spread, random)

                Math.toDegrees(acos(shot.dot(direction).coerceIn(-1.0, 1.0)))
            }

            checkThat(angles.max() <= spread + 1e-6 && angles.max() > spread * 0.95) {
                "The widest of 2000 shots is ${angles.max()} degrees off"
            }
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun grazingShotsBounceOffArmor(helper: GameTestHelper) {
        val plate = ArmorPlate(ArmorMaterial.Steel, Quantity(12.0, MILLI * METER), Vec3(0.0, 0.0, 1.0))
        val sabot = !Eln2Tools.ELECTRIC_RAILGUN_OPTIONS.ballistics.penetration
        val slug = !ELECTRIC_OPTIONS.ballistics.penetration

        fun direction(degrees: Double) = Vec3(sin(Math.toRadians(degrees)), 0.0, -cos(Math.toRadians(degrees)))

        checkClose(0.012, !plate.effectiveThickness(direction(0.0)), 1e-9, "Thickness for a straight hit")
        checkClose(0.024, !plate.effectiveThickness(direction(60.0)), 1e-9, "Thickness at 60 degrees")

        checkThat(slug < !plate.effectiveThickness(direction(0.0))) {
            "A coilgun goes through the armor"
        }

        checkThat(sabot > !plate.effectiveThickness(direction(75.0))) {
            "A sabot does not go through the armor at 75 degrees"
        }

        checkThat(sabot < !plate.effectiveThickness(direction(82.0)) && plate.deflects(direction(82.0))) {
            "A sabot does not bounce off at 82 degrees"
        }

        val deflected = plate.deflect(direction(82.0))

        checkThat(deflected.z > 0.0 && deflected.x > 0.9 && abs(deflected.length() - 1.0) < 1e-9) {
            "The sabot leaves towards $deflected"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun coilgunGoesThroughThreeTargets(helper: GameTestHelper) {
        val shooter = helper.placeShooter(COILGUN, 3000.0)
        val golems = listOf(11, 8, 5, 2).map { helper.placeGolem(it) }

        helper.startSequence()
            .thenExecuteAfter(5) {
                checkThat(shooter.shoot() == ShotResult.Fired) {
                    "The coilgun does not shoot"
                }

                checkClose(1000.0, shooter.energy, 1e-6, "Energy after a shot")
                checkClose(ROUNDS - 1.0, shooter.rounds.toDouble(), 0.0, "Nuggets after a shot")

                checkThat(shooter.shoot() == ShotResult.CoolingDown) {
                    "The coilgun can be fired again at once"
                }

                shooter.cooldowns.removeCooldown(COILGUN)

                checkThat(shooter.shoot() == ShotResult.NotCharged && shooter.rounds == ROUNDS - 1) {
                    "The coilgun shoots without enough energy"
                }
            }
            .thenExecuteAfter(6) {
                val damage = ELECTRIC_OPTIONS.ballistics.damage
                val factor = ELECTRIC_OPTIONS.ballistics.pierceFactor

                listOf(1.0, factor, factor * factor, 0.0).forEachIndexed { index, expected ->
                    checkClose(damage * expected, golems[index].damageTaken, 1.5, "Damage of target $index")
                }

                shooter.leave()
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun coilgunIsStoppedByWallsAndNeedsAmmunition(helper: GameTestHelper) {
        val shooter = helper.placeShooter(COILGUN, 12000.0)
        val golem = helper.placeGolem(4)

        for (y in 0..3) {
            helper.setBlock(arenaPosition(LANE, 8).above(y), Blocks.STONE)
        }

        helper.startSequence()
            .thenExecuteAfter(5) {
                checkThat(shooter.shoot() == ShotResult.Fired) {
                    "The coilgun does not shoot"
                }

                shooter.cooldowns.removeCooldown(COILGUN)
                shooter.inventory.setItem(9, ItemStack.EMPTY)

                checkThat(shooter.shoot() == ShotResult.OutOfAmmunition) {
                    "The coilgun shoots without ammunition"
                }

                checkClose(10000.0, shooter.energy, 1e-6, "Energy")
            }
            .thenExecuteAfter(6) {
                checkClose(0.0, golem.damageTaken, 0.0, "Damage of the golem behind the wall")
                helper.assertBlockPresent(Blocks.STONE, arenaPosition(LANE, 8).above())
                shooter.leave()
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun coilgunChargesFromPowerCellsWhileItIsHeld(helper: GameTestHelper) {
        val shooter = helper.placeShooter(COILGUN, 0.0)

        shooter.inventory.setItem(10, POWER_CELL.createStack())
        shooter.inventory.setItem(11, POWER_CELL.createStack())

        val cellsBefore = shooter.energyInCells()

        helper.startSequence()
            .thenExecuteFor(100) { shooter.live() }
            .thenExecute {
                ChargedItem.storeReceivedEnergy(shooter)

                val energy = shooter.energy
                val used = cellsBefore - shooter.energyInCells()

                checkClose(!ELECTRIC_OPTIONS.chargingPower * 5.0, energy, 250.0, "Energy after 5 seconds")

                checkThat(used >= energy) {
                    "The cells lost $used J, but the coilgun has $energy J"
                }

                shooter.inventory.selected = 1
            }
            .thenExecuteFor(2) { shooter.live() }
            .thenExecute {
                val energy = COILGUN.getEnergy(shooter.inventory.getItem(0))

                shooter.live()

                checkThat(energy >= !ELECTRIC_OPTIONS.shotEnergy - 250.0) {
                    "The coilgun lost its charge when it was put away, it has $energy J"
                }
            }
            .thenExecuteFor(40) { shooter.live() }
            .thenExecute {
                checkThat(COILGUN.getEnergy(shooter.inventory.getItem(0)) < !ELECTRIC_OPTIONS.chargingPower * 5.5) {
                    "The coilgun charges while it is not held"
                }

                shooter.leave()
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun oneLithiumIronPhosphateCellChargesTheRailgun(helper: GameTestHelper) {
        val shooter = helper.placeShooter(RAILGUN, 0.0)

        shooter.inventory.setItem(10, Eln2InventoryPower.LITHIUM_IRON_PHOSPHATE_POWER_CELL.get().createStack())

        helper.startSequence()
            .thenExecuteFor(40) { shooter.live() }
            .thenExecute {
                ChargedItem.storeReceivedEnergy(shooter)

                val expected = !Eln2Tools.ELECTRIC_RAILGUN_OPTIONS.chargingPower * 2.0

                checkClose(expected, shooter.energy, 500.0, "Energy after 2 seconds")
                shooter.leave()
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun railgunNeedsItsSequenceAndKillsAGolem(helper: GameTestHelper) {
        val shooter = helper.placeShooter(RAILGUN, 60000.0)
        val golems = listOf(9, 5).map { helper.placeGolem(it) }

        helper.startSequence()
            .thenExecuteAfter(5) {
                RAILGUN.use(helper.level, shooter, InteractionHand.MAIN_HAND)

                checkThat(shooter.shoot() == ShotResult.NotReady && GunShooters.beginSequence(shooter)) {
                    "The railgun does not start its sequence"
                }
            }
            .thenExecuteFor(10) { shooter.live() }
            .thenExecute {
                checkThat(shooter.shoot() == ShotResult.NotReady && shooter.rounds == ROUNDS) {
                    "The railgun shoots before it is charged"
                }
            }
            .thenExecuteFor(9) { shooter.live() }
            .thenExecute {
                checkThat(shooter.shoot() == ShotResult.Fired) {
                    "The railgun does not shoot"
                }

                checkThat(golems.none { it.isAlive }) {
                    "The golems have ${golems.map { it.health }} health left"
                }

                checkClose(10000.0, shooter.energy, 1e-6, "Energy after a shot")
                shooter.leave()
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun puttingTheRailgunAwayStopsItsSequence(helper: GameTestHelper) {
        val shooter = helper.placeShooter(RAILGUN, 60000.0)

        helper.startSequence()
            .thenExecuteAfter(5) { GunShooters.beginSequence(shooter) }
            .thenExecuteFor(10) { shooter.live() }
            .thenExecute { shooter.inventory.selected = 1 }
            .thenExecuteFor(2) { shooter.live() }
            .thenExecute { shooter.inventory.selected = 0 }
            .thenExecuteFor(20) { shooter.live() }
            .thenExecute {
                checkThat(shooter.shoot() == ShotResult.NotReady) {
                    "The railgun shoots although it was put away"
                }

                shooter.leave()
            }
            .thenSucceed()
    }

    private fun ServerPlayer.shootRailgun() {
        cooldowns.removeCooldown(RAILGUN)
        checkThat(RAILGUN.shoot(this, NORTH, 0.0) == ShotResult.Fired) { "The railgun does not shoot" }
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun railgunBreaksWhatAPickaxeCanBreak(helper: GameTestHelper) {
        val shooter = helper.placeShooter(RAILGUN, 200000.0)
        val target = arenaPosition(LANE, 6).above()
        var protected: BlockPos? = null

        val protection = Consumer<BlockEvent.BreakEvent> {
            if (it.pos == protected) {
                it.isCanceled = true
            }
        }

        fun place(block: net.minecraft.world.level.block.Block) {
            for (x in LANE - 1..LANE + 1) {
                for (y in 0..2) {
                    helper.setBlock(arenaPosition(x, 6).above(y), block)
                }
            }
        }

        fun countHoles() = (LANE - 1..LANE + 1).sumOf { x ->
            (0..2).count { y -> helper.getBlockState(arenaPosition(x, 6).above(y)).isAir }
        }

        helper.startSequence()
            .thenExecuteAfter(5) {
                place(Blocks.OBSIDIAN)
                shooter.shootRailgun()

                checkThat(countHoles() == 1) {
                    "A shot at obsidian leaves ${countHoles()} holes"
                }

                place(Blocks.BEDROCK)
                shooter.shootRailgun()

                checkThat(countHoles() == 0) {
                    "The railgun breaks bedrock"
                }

                place(Blocks.STONE)
                protected = helper.absolutePos(target)
                MinecraftForge.EVENT_BUS.addListener(protection)

                try {
                    shooter.shootRailgun()
                } finally {
                    MinecraftForge.EVENT_BUS.unregister(protection)
                }

                helper.assertBlockPresent(Blocks.STONE, target)
                helper.assertEntityNotPresent(EntityType.ITEM)
                shooter.leave()
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun attachmentsAreKeptInTheGun(helper: GameTestHelper) {
        val gun = ItemStack(COILGUN)
        val light = ItemStack(Eln2Tools.GUN_FLASHLIGHT.get())
        val scope = ItemStack(Eln2Tools.SCOPE.get())

        checkThat(GunAttachments.get(gun, AttachmentSlot.Sight).`is`(Eln2Tools.IRON_SIGHTS.get())) {
            "A new coilgun has no iron sights"
        }

        checkThat(!GunAttachments.canInstall(gun, AttachmentSlot.Side, scope)) {
            "The scope fits the side rail"
        }

        GunAttachments.set(gun, AttachmentSlot.Sight, scope)
        GunAttachments.set(gun, AttachmentSlot.Side, light)

        val copy = ItemStack.of(gun.save(net.minecraft.nbt.CompoundTag()))

        checkClose(8.0, GunAttachments.sight(copy)!!.zoom, 0.0, "Zoom of the scope")

        checkThat(GunAttachments.light(copy) === Eln2Tools.GUN_LIGHT_MODEL) {
            "The flashlight does not shine"
        }

        GunAttachments.setSwitchedOn(copy, AttachmentSlot.Side, false)

        checkThat(GunAttachments.light(copy) == null && !GunAttachments.get(copy, AttachmentSlot.Side).isEmpty) {
            "The flashlight can't be switched off"
        }

        GunAttachments.setSwitchedOn(copy, AttachmentSlot.Side, true)

        checkThat(GunAttachments.light(copy) != null) {
            "The flashlight can't be switched on again"
        }

        GunAttachments.set(copy, AttachmentSlot.Sight, ItemStack.EMPTY)

        checkThat(GunAttachments.sight(copy) == null) {
            "The scope can't be removed"
        }

        helper.succeed()
    }

    private fun GameTestHelper.placeTarget(z: Int, plate: Item, count: Int): BallisticTestTargetBlockEntity {
        val position = arenaPosition(LANE, z).above()

        setBlock(position.below(), Blocks.STONE)

        setBlock(
            position,
            Eln2Tools.BALLISTIC_TEST_TARGET.block.get().defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH)
        )

        val target = getBlockEntity(position) as BallisticTestTargetBlockEntity

        repeat(count) {
            checkThat(target.canInsert(ItemStack(plate))) {
                "The target does not take plate $it"
            }

            target.insertPlate(ItemStack(plate))
        }

        return target
    }

    private fun BallisticTestTargetBlockEntity.checkOutcome(expected: StrikeOutcome) {
        val strike = lastStrike

        checkThat(strike != null && strike.outcome == expected && marks.size == 1) {
            "Expected $expected with one mark, got ${strike?.outcome} with ${marks.size}"
        }
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun testTargetMeasuresSlugsUntilAPlateStopsThem(helper: GameTestHelper) {
        val shooter = helper.placeShooter(COILGUN, 12000.0)
        val paper = helper.placeTarget(10, Items.AIR, 0)
        val iron = helper.placeTarget(8, Eln2Ingredients.IRON_PLATE.get(), 1)
        val steel = helper.placeTarget(6, Eln2Ingredients.STEEL_PLATE.get(), 1)
        val hidden = helper.placeTarget(4, Items.AIR, 0)

        GunProjectiles.launch(shooter, COILGUN.createShot(), NORTH)

        helper.runAfterDelay(10) {
            paper.checkOutcome(StrikeOutcome.Pierced)
            iron.checkOutcome(StrikeOutcome.Pierced)
            steel.checkOutcome(StrikeOutcome.Stopped)

            checkThat(hidden.lastStrike == null) {
                "The slug went through steel"
            }

            val strike = paper.lastStrike!!
            val copy = SurfaceStrike.load(strike.save())

            checkClose(95.0, !strike.speed, 5.0, "Speed of the slug")
            checkClose(0.5 * 0.009 * !strike.speed * !strike.speed, !strike.energy, 1e-6, "Energy of the slug")
            checkClose(0.0, strike.angle, 1.0, "Angle of the slug")
            checkClose(3.0e-3, !iron.lastStrike!!.resistance, 1e-5, "Resistance of an iron plate")
            checkClose(!strike.energy, !copy.energy, 1e-9, "Saved energy")
            checkClose(!strike.penetration, !copy.penetration, 1e-12, "Saved penetration")
            helper.succeed()
        }
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun ceramicPlateCracksAndShatters(helper: GameTestHelper) {
        val shooter = helper.placeShooter(COILGUN, 12000.0)
        val target = helper.placeTarget(8, Eln2Ingredients.BORON_CARBIDE_PLATE.get(), 2)
        val resistances = ArrayList<Double>()
        val sequence = helper.startSequence()

        repeat(4) {
            sequence
                .thenExecute { GunProjectiles.launch(shooter, COILGUN.createShot(), NORTH) }
                .thenIdle(8)
                .thenExecute { resistances.add(!target.lastStrike!!.resistance) }
        }

        sequence
            .thenExecute {
                checkClose(18.0e-3, resistances[0], 1e-4, "Resistance of two new plates")

                resistances.zipWithNext().forEach { (before, after) ->
                    checkClose(0.65, after / before, 0.01, "Strength that is left after a hit")
                }

                checkThat(target.plates.count == 1 && target.marks.isEmpty()) {
                    "${target.plates} with ${target.marks.size} marks are left"
                }
            }
            .thenSucceed()
    }

    private fun carrierWith(front: Item, back: Item = Items.AIR) = ItemStack(CARRIER).also {
        CARRIER.setPlate(it, PlatePocket.Front, ItemStack(front))
        CARRIER.setPlate(it, PlatePocket.Back, ItemStack(back))
    }

    /**
     * The shots fly to the north, so a zombie that faces south is hit on the front.
     * */
    private fun GameTestHelper.placeWearer(z: Int, carrier: ItemStack, bodyYaw: Float): Zombie {
        val zombie = spawnWithNoFreeWill(EntityType.ZOMBIE, arenaPosition(LANE, z))

        zombie.setItemSlot(EquipmentSlot.CHEST, carrier)
        zombie.yRot = bodyYaw
        zombie.yBodyRot = bodyYaw
        zombie.yHeadRot = bodyYaw

        return zombie
    }

    private fun GameTestHelper.shootWearer(carrier: ItemStack, bodyYaw: Float): Double {
        val shooter = placeShooter(COILGUN, 12000.0)
        val zombie = placeWearer(10, carrier, bodyYaw)
        val chest = zombie.position().add(0.0, zombie.bbHeight * 0.6, 0.0)

        GunProjectiles.launch(shooter, COILGUN.createShot(), chest.subtract(shooter.eyePosition).normalize())
        val damage = (zombie.maxHealth - zombie.health).toDouble()

        zombie.discard()
        shooter.leave()

        return damage
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun wornPlatesStopSlugsFromTheirSide(helper: GameTestHelper) {
        val steel = Eln2Ingredients.STEEL_PLATE.get()
        val unprotected = helper.shootWearer(carrierWith(Items.AIR), FACING_SHOOTER)
        val front = helper.shootWearer(carrierWith(steel), FACING_SHOOTER)
        val iron = helper.shootWearer(carrierWith(Eln2Ingredients.IRON_PLATE.get()), FACING_SHOOTER)
        val exposedBack = helper.shootWearer(carrierWith(steel), FACING_AWAY)
        val coveredBack = helper.shootWearer(carrierWith(Items.AIR, steel), FACING_AWAY)
        val side = helper.shootWearer(carrierWith(steel, steel), FACING_ASIDE)

        checkThat(unprotected > 8.0) { "The slug only does $unprotected damage" }
        checkThat(front in 0.1..2.0) { "The slug does $front damage through a steel plate" }
        checkThat(coveredBack in 0.1..2.0) { "The slug does $coveredBack damage through the plate on the back" }
        checkThat(iron > front && iron < 0.5 * unprotected) { "The slug does $iron damage through an iron plate" }
        checkThat(exposedBack > 0.5 * unprotected) { "The front plate protects the back, damage $exposedBack" }
        checkThat(side > 0.5 * unprotected) { "The plates protect the side, damage $side" }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun uraniumBurnsAfterItGoesThroughAPlate(helper: GameTestHelper) {
        val shooter = helper.placeShooter(COILGUN, 0.0)
        val boronCarbide = Eln2Ingredients.BORON_CARBIDE_PLATE.get()

        fun burns(cartridge: CartridgeItem, plate: Item): Boolean {
            val zombie = helper.placeWearer(10, carrierWith(plate), FACING_SHOOTER)
            val chest = zombie.position().add(0.0, zombie.bbHeight * 0.6, 0.0)
            val shot = GunShot(Eln2Firearms.SNIPER_RIFLE.get(), cartridge)

            GunProjectiles.launch(shooter, shot, chest.subtract(shooter.eyePosition).normalize())
            checkThat(zombie.health < zombie.maxHealth) { "$cartridge misses" }

            return (zombie.remainingFireTicks > 0).also { zombie.discard() }
        }

        val uranium = Eln2Firearms.DEPLETED_URANIUM_CARTRIDGE.get()

        checkThat(burns(uranium, boronCarbide)) { "Uranium does not burn behind a plate" }
        checkThat(!burns(uranium, Items.AIR)) { "Uranium burns without going through a plate" }

        checkThat(!burns(Eln2Firearms.ARMOR_PIERCING_HEAVY_CARTRIDGE.get(), boronCarbide)) {
            "Cemented carbide burns behind a plate"
        }

        shooter.leave()
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun impactMessageKeepsItsContent(helper: GameTestHelper) {
        val gun = Eln2Firearms.SNIPER_RIFLE.get()
        val pierced = GunImpactMessage(3, gun, Vec3.ZERO, NORTH, ImpactKind.Metal, null, false, true, null)
        val stopped = GunImpactMessage(4, gun, Vec3.ZERO, NORTH, ImpactKind.Glass, null, true, false, null)
        val bounced = GunImpactMessage(5, gun, Vec3.ZERO, NORTH, ImpactKind.Metal, null, false, false, NORTH)

        val decoded = listOf(pierced, stopped, bounced).map {
            val buffer = FriendlyByteBuf(Unpooled.buffer())

            GunImpactMessage.encode(it, buffer)
            GunImpactMessage.decode(buffer)
        }

        checkThat(decoded.map { it.projectileId } == listOf(3, 4, 5)) { "The numbers changed" }
        checkThat(decoded.map { it.isPierced } == listOf(true, false, false)) { "The outcomes changed" }
        checkThat(decoded.map { it.throwsBurningMetal } == listOf(true, false, false)) { "The sparks changed" }
        checkThat(decoded.last().velocity == NORTH) { "The bullet bounces with ${decoded.last().velocity}" }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun wornCeramicsCrackAndShatter(helper: GameTestHelper) {
        val shooter = helper.placeShooter(COILGUN, 12000.0)
        val plate = Eln2Ingredients.ALUMINA_PLATE.get()
        val zombie = helper.placeWearer(10, carrierWith(plate, plate), FACING_SHOOTER)
        val chest = zombie.position().add(0.0, zombie.bbHeight * 0.6, 0.0)
        val hits = ArrayList<Int>()

        repeat(4) {
            zombie.health = zombie.maxHealth
            zombie.invulnerableTime = 0
            GunProjectiles.launch(shooter, COILGUN.createShot(), chest.subtract(shooter.eyePosition).normalize())
            hits.add(CARRIER.plateIn(zombie.getItemBySlot(EquipmentSlot.CHEST), PlatePocket.Front).plateHits)
        }

        val carrier = zombie.getItemBySlot(EquipmentSlot.CHEST)

        checkThat(hits == listOf(1, 2, 3, 0)) { "The plate had $hits hits" }
        checkThat(CARRIER.plateIn(carrier, PlatePocket.Front).isEmpty) { "The front plate did not shatter" }
        checkThat(CARRIER.plateIn(carrier, PlatePocket.Back).plateHits == 0) { "The back plate cracked" }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun platesGiveArmorAndWeight(helper: GameTestHelper) {
        val zombie = helper.placeWearer(10, carrierWith(Items.AIR), FACING_SHOOTER)
        val steel = Eln2Ingredients.STEEL_PLATE.get()

        fun wear(carrier: ItemStack) = zombie.setItemSlot(EquipmentSlot.CHEST, carrier)

        fun measure() = Pair(
            zombie.getAttributeValue(Attributes.ARMOR), zombie.getAttributeValue(Attributes.MOVEMENT_SPEED)
        )

        var empty = Pair(0.0, 0.0)

        helper.startSequence()
            .thenExecuteAfter(2) {
                empty = measure()
                wear(carrierWith(steel, steel))
            }
            .thenExecuteAfter(2) {
                val (armor, speed) = measure()

                checkClose(4.0, armor - empty.first, 1e-6, "Armor of two steel plates")
                checkClose(0.941, speed / empty.second, 0.002, "Speed with two steel plates")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun crackedPlatesStayCracked(helper: GameTestHelper) {
        val shooter = helper.placeShooter(COILGUN, 12000.0)
        val plate = Eln2Ingredients.BORON_CARBIDE_PLATE.get()
        val target = helper.placeTarget(8, plate, 2)

        GunProjectiles.launch(shooter, COILGUN.createShot(), NORTH)

        helper.runAfterDelay(10) {
            shooter.inventory.clearContent()
            target.takePlates(shooter, true)

            val plates = shooter.inventory.items.filter { it.`is`(plate) }
            val cracked = plates.first { it.plateHits > 0 }

            checkThat(plates.sumOf { it.count } == 2 && cracked.count == 1 && cracked.plateHits == 1) {
                "The target gave back $plates"
            }

            target.insertPlate(cracked)
            checkThat(!target.canInsert(cracked)) { "The target stacks cracked plates" }
            checkThat(target.removePlates().single().plateHits == 1) { "The target repaired a plate" }

            helper.succeed()
        }
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun carrierTakesPlatesFromTheCursor(helper: GameTestHelper) {
        val player = helper.placeServerPlayer(arenaPosition(LANE, 10))
        val carrier = ItemStack(CARRIER)
        val slot = Slot(player.inventory, 9, 0, 0)
        var cursor = ItemStack(Eln2Ingredients.TITANIUM_PLATE.get(), 3)

        val access = object : SlotAccess {
            override fun get() = cursor

            override fun set(pCarried: ItemStack): Boolean {
                cursor = pCarried
                return true
            }
        }

        slot.set(carrier)

        fun click(button: ClickAction) =
            CARRIER.overrideOtherStackedOnMe(carrier, cursor, slot, button, player, access)

        checkThat(!click(ClickAction.PRIMARY)) { "A left click fills the carrier" }
        repeat(3) { click(ClickAction.SECONDARY) }
        checkThat(cursor.count == 1) { "The carrier took ${3 - cursor.count} plates" }

        cursor = ItemStack.EMPTY
        checkThat(click(ClickAction.SECONDARY)) { "The carrier keeps its plates" }

        checkThat(
            cursor.`is`(Eln2Ingredients.TITANIUM_PLATE.get()) &&
                CARRIER.plateIn(carrier, PlatePocket.Back).isEmpty &&
                !CARRIER.plateIn(carrier, PlatePocket.Front).isEmpty
        ) {
            "The carrier gave $cursor"
        }

        cursor = ItemStack(Items.DIRT)
        checkThat(!click(ClickAction.SECONDARY) && cursor.count == 1) { "The carrier takes dirt" }

        player.leave()
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun testTargetSurvivesSabots(helper: GameTestHelper) {
        val shooter = helper.placeShooter(RAILGUN, 200000.0)
        val thin = helper.placeTarget(9, Eln2Ingredients.STEEL_PLATE.get(), 4)
        val thick = helper.placeTarget(6, Eln2Ingredients.STEEL_PLATE.get(), 16)

        checkThat(!thick.canInsert(ItemStack(Eln2Ingredients.STEEL_PLATE.get()))) {
            "The target takes more plates than it holds"
        }

        checkThat(!thin.canInsert(ItemStack(Eln2Ingredients.IRON_PLATE.get()))) {
            "The target mixes plates"
        }

        GunProjectiles.launch(shooter, RAILGUN.createShot(), NORTH)

        helper.runAfterDelay(5) {
            thin.checkOutcome(StrikeOutcome.Pierced)
            thick.checkOutcome(StrikeOutcome.Stopped)

            checkClose(
                !thin.lastStrike!!.penetration - !thin.lastStrike!!.resistance, !thick.lastStrike!!.penetration,
                1e-3, "Penetration that is left behind the first target"
            )

            checkThat(!thin.isRemoved && !thick.isRemoved) {
                "The sabot broke a target"
            }

            thin.takePlates(shooter, true)

            checkThat(shooter.inventory.countItem(Eln2Ingredients.STEEL_PLATE.get()) == 4 && thin.marks.isEmpty()) {
                "The plates did not come back"
            }

            helper.succeed()
        }
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun gunTableInstallsAttachments(helper: GameTestHelper) {
        val shooter = helper.placeShooter(COILGUN, 5000.0)
        val position = arenaPosition(LANE, 12)
        val inventory = shooter.inventory

        helper.setBlock(position, Eln2Tools.GUN_TABLE.block.get())
        inventory.setItem(12, ItemStack(Eln2Tools.SCOPE.get()))
        inventory.setItem(13, ItemStack(Eln2Tools.LASER_SIGHT.get()))

        val menu = GunTableMenu(
            1, inventory, ContainerLevelAccess.create(helper.level, helper.absolutePos(position))
        )

        fun slotOf(item: Item) = menu.slots.indexOfFirst { it.container === inventory && it.item.`is`(item) }
        fun tableSlot(slot: AttachmentSlot) = menu.slots[1 + slot.ordinal]
        fun count(item: Item) = inventory.countItem(item)

        checkThat(menu.stillValid(shooter) && !tableSlot(AttachmentSlot.Side).isActive) {
            "The empty table shows slots for attachments"
        }

        menu.quickMoveStack(shooter, slotOf(Eln2Tools.LASER_SIGHT.get()))

        checkThat(count(Eln2Tools.LASER_SIGHT.get()) == 1) {
            "The table takes a laser without a gun"
        }

        menu.quickMoveStack(shooter, slotOf(COILGUN))
        menu.quickMoveStack(shooter, slotOf(Eln2Tools.LASER_SIGHT.get()))
        menu.quickMoveStack(shooter, slotOf(Eln2Tools.SCOPE.get()))

        checkThat(tableSlot(AttachmentSlot.Side).item.`is`(Eln2Tools.LASER_SIGHT.get())) {
            "The laser is not installed"
        }

        checkThat(tableSlot(AttachmentSlot.Sight).item.`is`(Eln2Tools.IRON_SIGHTS.get())) {
            "The scope replaced the iron sights without removing them"
        }

        menu.quickMoveStack(shooter, 1 + AttachmentSlot.Sight.ordinal)
        menu.quickMoveStack(shooter, slotOf(Eln2Tools.SCOPE.get()))

        checkThat(count(Eln2Tools.IRON_SIGHTS.get()) == 1 && count(Eln2Tools.SCOPE.get()) == 0) {
            "The iron sights are not swapped for the scope"
        }

        menu.clicked(1 + AttachmentSlot.Side.ordinal, 0, ClickType.PICKUP, shooter)

        checkThat(menu.carried.`is`(Eln2Tools.LASER_SIGHT.get()) && !tableSlot(AttachmentSlot.Side).hasItem()) {
            "The laser can't be picked up"
        }

        menu.clicked(1 + AttachmentSlot.Side.ordinal, 0, ClickType.PICKUP, shooter)
        menu.removed(shooter)

        val gun = inventory.items.single { it.item === COILGUN }

        checkClose(5000.0, COILGUN.getEnergy(gun), 1e-6, "Energy of the gun")

        checkThat(
            GunAttachments.sight(gun)?.zoom == 8.0 && GunAttachments.laser(gun) != null &&
                count(Eln2Tools.LASER_SIGHT.get()) == 0
        ) {
            "The gun comes back with ${GunAttachments.all(gun)}"
        }

        shooter.leave()
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun aimingNeedsASight(helper: GameTestHelper) {
        val shooter = helper.placeShooter(COILGUN, 0.0)

        fun aim(): Boolean {
            shooter.stopUsingItem()
            COILGUN.use(helper.level, shooter, InteractionHand.MAIN_HAND)

            return shooter.isUsingItem
        }

        checkThat(aim()) {
            "The player does not aim with iron sights"
        }

        GunAttachments.set(shooter.mainHandItem, AttachmentSlot.Sight, ItemStack.EMPTY)

        checkThat(!aim()) {
            "The player aims without a sight"
        }

        shooter.leave()
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun projectilesInheritTheVelocityOfTheShooter(helper: GameTestHelper) {
        val shooter = helper.placeShooter(COILGUN, 0.0)
        val step = 0.3

        fun move(distance: Double) {
            shooter.setPos(shooter.x + distance, shooter.y, shooter.z)
            shooter.live()
        }

        fun sidewaysSpeed(): Double {
            val projectile = GunProjectiles.launch(shooter, COILGUN.createShot(), NORTH)
            val offset = projectile.position.subtract(shooter.eyePosition)

            return !ELECTRIC_OPTIONS.ballistics.muzzleSpeed * offset.x / -offset.z
        }

        repeat(6) { move(0.0) }
        checkClose(0.0, sidewaysSpeed(), 0.01, "Sideways speed from a standing shooter")

        repeat(6) { move(step) }
        checkClose(step * 20.0, sidewaysSpeed(), 0.6, "Sideways speed from a moving shooter")

        move(-7.0)
        checkClose(0.0, sidewaysSpeed(), 0.01, "Sideways speed from a teleported shooter")

        shooter.leave()
        helper.succeed()
    }

    private fun ServerPlayer.live() {
        PlayerPowerManager.tick(this)
        ChargedItem.onPlayerTickEnd(this)
        GunShooters.onPlayerTickEnd(this)
    }

    private fun ServerPlayer.energyInCells() = inventory.items.filter { it.item == POWER_CELL }.sumOf {
        !POWER_CELL.getEnergy(it)
    }
}
