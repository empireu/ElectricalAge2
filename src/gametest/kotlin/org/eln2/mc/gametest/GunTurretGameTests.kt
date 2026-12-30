package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.entity.EntityType
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.Vec3
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.*
import org.eln2.mc.MODID
import org.eln2.mc.common.content.guns.BallisticFlight
import org.eln2.mc.common.content.guns.BallisticOptions
import org.eln2.mc.common.content.guns.FireControl
import org.eln2.mc.common.content.guns.GunItem
import org.eln2.mc.common.content.guns.GunProjectile
import org.eln2.mc.common.content.guns.GunTurretBlockEntity
import org.eln2.mc.common.content.modules.Eln2Firearms
import org.eln2.mc.common.content.modules.Eln2Tools

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object GunTurretGameTests {
    private const val SAMPLES = 200
    private val TURRET = arenaPosition(8, 13)
    private val TARGET = arenaPosition(8, 4)

    private fun GameTestHelper.placeTurret(gun: GunItem): GunTurretBlockEntity {
        for (x in 0..15) {
            for (z in 0..15) {
                setBlock(arenaPosition(x, z).below(), Blocks.STONE)
            }

            for (y in 0..3) {
                listOf(
                    arenaPosition(x, 0), arenaPosition(x, 15), arenaPosition(0, x), arenaPosition(15, x)
                ).forEach { setBlock(it.above(y), Blocks.BARRIER) }
            }
        }

        setBlock(TURRET, Eln2Firearms.GUN_TURRET.block.get())

        val turret = getBlockEntity(TURRET) as GunTurretBlockEntity

        turret.exchangeGun(ItemStack(gun))

        return turret
    }

    private fun checkKills(helper: GameTestHelper, gun: GunItem, ticks: Long) {
        val turret = helper.placeTurret(gun)
        val husk = helper.spawnWithNoFreeWill(EntityType.HUSK, TARGET)

        helper.runAfterDelay(ticks) {
            checkThat(!husk.isAlive) { "The husk still has ${husk.health} health, target ${turret.target}" }
            helper.succeed()
        }
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun turretKillsWithAutomaticRifle(helper: GameTestHelper) =
        checkKills(helper, Eln2Firearms.AUTOMATIC_RIFLE.get(), 60)

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun turretKillsWithSniperRifle(helper: GameTestHelper) =
        checkKills(helper, Eln2Firearms.SNIPER_RIFLE.get(), 80)

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun turretKillsWithCoilgun(helper: GameTestHelper) = checkKills(helper, Eln2Tools.COILGUN.get(), 120)

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun turretKillsWithRailgun(helper: GameTestHelper) = checkKills(helper, Eln2Tools.RAILGUN.get(), 100)

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun turretIgnoresAnimalsAndPlayers(helper: GameTestHelper) {
        val turret = helper.placeTurret(Eln2Firearms.AUTOMATIC_RIFLE.get())
        val cow = helper.spawnWithNoFreeWill(EntityType.COW, TARGET)
        val player = helper.placeServerPlayer(arenaPosition(4, 4))

        helper.runAfterDelay(40) {
            checkThat(turret.target == null) { "The turret aims at ${turret.target}" }
            checkThat(cow.health == cow.maxHealth && player.health == player.maxHealth) { "The turret shoots friends" }
            player.leave()
            helper.succeed()
        }
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun turretHoldsFireBehindPlayers(helper: GameTestHelper) {
        val turret = helper.placeTurret(Eln2Firearms.AUTOMATIC_RIFLE.get())
        val player = helper.placeServerPlayer(arenaPosition(8, 8))
        val husk = helper.spawnWithNoFreeWill(EntityType.HUSK, TARGET)

        helper.runAfterDelay(40) {
            checkThat(turret.target === husk) { "The turret aims at ${turret.target}" }
            checkThat(husk.health == husk.maxHealth) { "The turret shoots past a player" }
            player.leave()

            helper.runAfterDelay(60) {
                checkThat(!husk.isAlive) { "The turret does not shoot after the player left" }
                helper.succeed()
            }
        }
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun turretDoesNotSeeThroughWalls(helper: GameTestHelper) {
        val turret = helper.placeTurret(Eln2Firearms.AUTOMATIC_RIFLE.get())

        for (x in 0..15) {
            for (y in 0..3) {
                helper.setBlock(arenaPosition(x, 7).above(y), Blocks.STONE)
            }
        }

        val husk = helper.spawnWithNoFreeWill(EntityType.HUSK, TARGET)

        helper.runAfterDelay(40) {
            checkThat(turret.target == null && husk.health == husk.maxHealth) { "The turret aims at ${turret.target}" }
            helper.succeed()
        }
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun turretKeepsItsGun(helper: GameTestHelper) {
        val gun = Eln2Firearms.SNIPER_RIFLE.get()
        val turret = helper.placeTurret(gun)
        val copy = GunTurretBlockEntity(turret.blockPos, turret.blockState)

        copy.load(turret.saveWithoutMetadata())
        checkThat(copy.gunStack.item === gun) { "The loaded turret has ${copy.gunStack}" }

        val taken = turret.exchangeGun(ItemStack.EMPTY)

        checkThat(taken.item === gun && turret.gunStack.isEmpty) { "Took $taken out of the turret" }
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun fireControlLeadsMovingTargets(helper: GameTestHelper) {
        fun miss(ballistics: BallisticOptions, distance: Double): Double {
            val start = Vec3(0.0, 80.0, 0.0)
            val target = Vec3(3.0, 77.0, -distance)
            val speed = Vec3(4.0, 0.0, 1.0)
            val direction = FireControl.findDirection(ballistics, start, target, speed)
            val flight = BallisticFlight(ballistics, start, direction.scale(!ballistics.muzzleSpeed))
            var closest = Double.MAX_VALUE
            var time = 0.0

            repeat(60) {
                val steps = flight.stepsFor(GunProjectile.TICK)

                repeat(steps) {
                    val previousPosition = flight.position
                    val dt = GunProjectile.TICK / steps

                    flight.advance(dt)

                    for (sample in 0..SAMPLES) {
                        val fraction = sample.toDouble() / SAMPLES
                        val meetingPoint = target.add(speed.scale(time + fraction * dt))
                        val position = previousPosition.lerp(flight.position, fraction)

                        closest = minOf(closest, position.distanceTo(meetingPoint))
                    }

                    time += dt
                }
            }

            return closest
        }

        val guns = mapOf(
            "coilgun" to Eln2Tools.ELECTRIC_COILGUN_OPTIONS.ballistics,
            "subsonic" to Eln2Firearms.SUBSONIC_RIFLE_CARTRIDGE.get().ballistics,
            "heavy" to Eln2Firearms.HEAVY_CARTRIDGE.get().ballistics
        )

        guns.forEach { (name, ballistics) ->
            listOf(10.0, 45.0, 120.0, 190.0).forEach { distance ->
                checkClose(0.0, miss(ballistics, distance), 0.1, "Miss of the $name gun at $distance m")
            }
        }

        listOf(Eln2Firearms.RIFLE_CARTRIDGE.get(), Eln2Firearms.HEAVY_CARTRIDGE.get()).forEach { cartridge ->
            listOf(300.0, 500.0).forEach { distance ->
                checkClose(0.0, miss(cartridge.ballistics, distance), 0.2, "Miss of $cartridge at $distance m")
            }
        }

        helper.succeed()
    }
}
