package org.eln2.mc.gametest

import net.minecraft.commands.arguments.EntityAnchorArgument
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.nbt.CompoundTag
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.projectile.Arrow
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.Vec3
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.*
import org.eln2.mc.MODID
import org.eln2.mc.common.content.ChargedItem
import org.eln2.mc.common.content.PlayerPowerManager
import org.eln2.mc.common.content.guns.ArmorMaterial
import org.eln2.mc.common.content.guns.ElectricGunItem
import org.eln2.mc.common.content.guns.GunRules
import org.eln2.mc.common.content.guns.GunShooters
import org.eln2.mc.common.content.guns.ShotResult
import org.eln2.mc.common.content.guns.StrikeOutcome
import org.eln2.mc.common.content.guns.SurfaceStrike
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2Tools
import org.eln2.mc.common.content.modules.Eln2Vehicles
import org.eln2.mc.common.content.vehicles.CarEntity
import org.eln2.mc.common.content.vehicles.CarOptions
import org.eln2.mc.common.content.vehicles.ColliderRotation
import org.eln2.mc.common.content.vehicles.RoadSurface
import org.eln2.mc.common.content.vehicles.VehicleColliders
import org.eln2.mc.common.content.vehicles.VehicleEntity
import org.eln2.mc.common.content.vehicles.VehicleItem
import org.eln2.mc.common.content.vehicles.VehicleMarks
import org.eln2.mc.common.content.vehicles.VehiclePartOptions
import org.eln2.mc.common.content.vehicles.VehicleSwitch
import org.eln2.mc.common.content.vehicles.VehicleSwitchMessage
import java.util.function.Supplier

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object VehicleGameTests {
    private const val NORTH_YAW = 180.0f
    private const val EAST_YAW = -90.0f
    private const val BACKSTOP_HEIGHT = 6
    private val BUGGY get() = Eln2Vehicles.BUGGY_ENTITY.get()
    private val ARMORED_CAR get() = Eln2Vehicles.ARMORED_CAR_ENTITY.get()

    private val VEHICLES get() = listOf(
        Eln2Vehicles.MOTORBIKE_OPTIONS.vehicle,
        Eln2Vehicles.BUGGY_OPTIONS.vehicle,
        Eln2Vehicles.ARMORED_CAR_OPTIONS.vehicle,
        Eln2Vehicles.HELICOPTER_OPTIONS.vehicle
    )

    private fun GameTestHelper.prepare() {
        for (x in 0..15) {
            for (z in 0..15) {
                setBlock(arenaPosition(x, z).below(), Blocks.STONE)
            }

            for (y in 0..BACKSTOP_HEIGHT) {
                setBlock(arenaPosition(x, 0).above(y), Blocks.BARRIER)
            }
        }
    }

    private fun GameTestHelper.placeVehicle(
        type: EntityType<CarEntity>, yaw: Float = NORTH_YAW, z: Int = 6
    ): CarEntity {
        prepare()

        val vehicle = checkNotNull(type.create(level))
        val position = absoluteVec(Vec3.atBottomCenterOf(arenaPosition(8, z)))

        vehicle.moveTo(position.x, position.y, position.z, yaw, 0.0f)
        vehicle.tank.fill(FluidStack(Eln2ForgeFluids.DIESEL.get(), 1000), IFluidHandler.FluidAction.EXECUTE)
        level.addFreshEntity(vehicle)

        return vehicle
    }

    private fun GameTestHelper.placeRider(vehicle: VehicleEntity): LivingEntity {
        val rider = spawnWithNoFreeWill(EntityType.HUSK, arenaPosition(8, 6))

        checkThat(rider.startRiding(vehicle, true)) {
            "The husk does not get in"
        }

        return rider
    }

    private fun GameTestHelper.placeShooter(gun: Supplier<out ElectricGunItem>): ServerPlayer {
        val player = placeServerPlayer(arenaPosition(8, 14))
        val stack = ItemStack(gun.get())

        gun.get().setEnergy(stack, 1e6)
        player.setGameMode(GameType.SURVIVAL)
        player.setItemInHand(InteractionHand.MAIN_HAND, stack)
        player.inventory.setItem(9, ItemStack(gun.get().electric.ammunition.get(), 8))
        player.setOnGround(true)

        return player
    }

    private fun ServerPlayer.prepareShot() {
        PlayerPowerManager.tick(this)
        ChargedItem.onPlayerTickEnd(this)
        GunShooters.onPlayerTickEnd(this)
    }

    private fun ServerPlayer.shootAt(target: Vec3) =
        GunShooters.fire(this, target.subtract(eyePosition).normalize(), 0.0)

    private val PIERCING_STRIKE = createStrike(StrikeOutcome.Pierced, 1.0)

    private fun createStrike(outcome: StrikeOutcome, damage: Double) = SurfaceStrike(
        damage = damage,
        outcome = outcome,
        speed = Quantity(100.0, METER_PER_SECOND),
        energy = Quantity(50.0, JOULE),
        angle = 0.0,
        penetration = Quantity(2.0, MILLI * METER),
        resistance = Quantity(1.0, MILLI * METER)
    )

    private fun partsBetween(vehicle: VehicleEntity, start: Vec3, end: Vec3): List<String> {
        val struck = ArrayList<String>()
        val before = vehicle.options.parts.associate { Pair(it.id, vehicle.partHealth.fraction(it.id)) }

        vehicle.findSurfaces(vehicle.toWorld(start), vehicle.toWorld(end)).forEach { surface ->
            surface.strike(PIERCING_STRIKE)

            vehicle.options.parts
                .filter { vehicle.partHealth.fraction(it.id) < before.getValue(it.id) && it.id !in struck }
                .forEach { struck.add(it.id) }
        }

        return struck
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun everyPartOfAVehicleCanBeHit(helper: GameTestHelper) {
        VEHICLES.forEach { options ->
            val colliders = VehicleColliders.of(options.id)

            options.parts.forEach { part ->
                checkThat(colliders.any { it.part == part.id }) {
                    "${options.id} has no collider for ${part.id}"
                }
            }

            colliders.forEach { collider ->
                checkThat(options.parts.any { it.id == collider.part }) {
                    "${options.id} does not have the part ${collider.part} of ${collider.name}"
                }
            }
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun shotsFlyThroughTheGapsOfTheBuggy(helper: GameTestHelper) {
        for (yaw in listOf(NORTH_YAW, EAST_YAW, 30.0f)) {
            val buggy = helper.placeVehicle(BUGGY, yaw)

            val throughTheCabin = partsBetween(buggy, Vec3(-3.0, 1.65, -0.3), Vec3(3.0, 1.65, -0.3))

            checkThat(throughTheCabin.isEmpty()) {
                "A shot through the open cabin hits $throughTheCabin"
            }

            val fromBehind = partsBetween(buggy, Vec3(0.0, 0.6, -3.0), Vec3(0.0, 0.6, -0.7))

            checkThat(fromBehind == listOf(VehiclePartOptions.ENGINE, VehiclePartOptions.FUEL_TANK)) {
                "A shot from behind hits $fromBehind"
            }

            val wheel = partsBetween(buggy, Vec3(3.0, 0.4, 1.05), Vec3(0.9, 0.4, 1.05))

            checkThat(wheel == listOf(VehiclePartOptions.WHEEL_FRONT_LEFT)) {
                "A shot at the front left wheel hits $wheel"
            }

            buggy.discard()
        }

        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun railgunBreaksTheEngineOfTheBuggy(helper: GameTestHelper) {
        val buggy = helper.placeVehicle(BUGGY)
        val shooter = helper.placeShooter(Eln2Tools.RAILGUN)

        buggy.setIgnition(true)

        helper.startSequence()
            .thenExecuteAfter(5) {
                shooter.mainHandItem.use(helper.level, shooter, InteractionHand.MAIN_HAND)

                checkThat(buggy.isEngineRunning && GunShooters.beginSequence(shooter)) {
                    "The buggy or the railgun does not start"
                }
            }
            .thenExecuteFor(41) { shooter.prepareShot() }
            .thenExecute {
                val result = shooter.shootAt(buggy.toWorld(Vec3(0.0, 0.6, -1.1)))

                checkThat(result == ShotResult.Fired) {
                    "The railgun does not shoot, $result"
                }
            }
            .thenExecuteAfter(3) {
                checkThat(buggy.isBroken && !buggy.isEngineRunning && !buggy.isIgnitionOn) {
                    "The buggy still works, its condition is ${buggy.partHealth.condition}"
                }

                buggy.setIgnition(true)

                checkThat(!buggy.isIgnitionOn) {
                    "A broken buggy can be started"
                }

                shooter.leave()
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun armorStopsSlugsAndLetsSabotsThrough(helper: GameTestHelper) {
        val car = helper.placeVehicle(ARMORED_CAR, EAST_YAW)
        val rider = helper.placeRider(car)
        val shooter = helper.placeShooter(Eln2Tools.COILGUN)

        helper.startSequence()
            .thenExecuteAfter(5) {
                val result = shooter.shootAt(rider.boundingBox.center)

                checkThat(result == ShotResult.Fired) {
                    "The coilgun does not shoot, $result"
                }
            }
            .thenExecuteAfter(5) {
                checkClose(rider.maxHealth.toDouble(), rider.health.toDouble(), 0.0, "Health of the rider")

                checkThat(car.partHealth.isDamaged && car.partHealth.condition > 0.95) {
                    "The slug leaves the armored car at ${car.partHealth.condition}"
                }

                val center = rider.boundingBox.center
                val fromTheSide = car.findSurfaces(center.add(0.0, 0.0, 5.0), center)

                val thickness = fromTheSide.sumOf {
                    !it.plate.effectiveThickness(Vec3(0.0, 0.0, -1.0))
                }

                checkThat(
                    thickness > 2.0 * !Eln2Tools.ELECTRIC_COILGUN_OPTIONS.ballistics.penetration &&
                        thickness < !Eln2Tools.ELECTRIC_RAILGUN_OPTIONS.ballistics.penetration
                ) {
                    "The side of the armored car is $thickness m thick"
                }

                shooter.leave()
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun arrowsHitTheRiderOfTheBuggyButNotOfTheArmoredCar(helper: GameTestHelper) {
        fun shootArrow(vehicle: VehicleEntity, rider: LivingEntity) {
            val target = rider.eyePosition
            val side = target.add(0.0, 0.0, 5.0)
            val arrow = Arrow(helper.level, side.x, side.y, side.z)

            arrow.isNoGravity = true
            arrow.shoot(0.0, 0.0, -1.0, 3.0f, 0.0f)
            helper.level.addFreshEntity(arrow)

            checkThat(vehicle.hasPassenger(rider)) {
                "The rider got out"
            }
        }

        val buggy = helper.placeVehicle(BUGGY, EAST_YAW)
        val rider = helper.placeRider(buggy)
        var armoredCar: CarEntity? = null
        var protectedRider: LivingEntity? = null

        helper.startSequence()
            .thenExecuteAfter(5) { shootArrow(buggy, rider) }
            .thenExecuteAfter(6) {
                checkThat(rider.health < rider.maxHealth) {
                    "The arrow does not hit the rider of the buggy"
                }

                rider.discard()
                buggy.discard()
                armoredCar = helper.placeVehicle(ARMORED_CAR, EAST_YAW)
                protectedRider = helper.placeRider(armoredCar!!)
            }
            .thenExecuteAfter(5) { shootArrow(armoredCar!!, protectedRider!!) }
            .thenExecuteAfter(6) {
                checkClose(
                    protectedRider!!.maxHealth.toDouble(), protectedRider!!.health.toDouble(), 0.0,
                    "Health of the rider of the armored car"
                )

                checkThat(armoredCar!!.partHealth.isDamaged && armoredCar!!.partHealth.condition > 0.98) {
                    "The arrow leaves the armored car at ${armoredCar!!.partHealth.condition}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun onlyThePassengerOfTheBuggyShoots(helper: GameTestHelper) {
        val driver = helper.placeServerPlayer(arenaPosition(5, 10))
        val passenger = helper.placeServerPlayer(arenaPosition(11, 10))
        val buggy = helper.placeVehicle(BUGGY)

        driver.startRiding(buggy)
        passenger.startRiding(buggy)

        checkThat(!GunRules.canShoot(driver) && GunRules.canShoot(passenger)) {
            "The driver can shoot or the passenger can't"
        }

        VehicleSwitchMessage(VehicleSwitch.Engine, true).apply(passenger)

        checkThat(!buggy.isIgnitionOn) {
            "The passenger starts the engine"
        }

        driver.stopRiding()

        checkThat(buggy.controllingPassenger == null && GunRules.canShoot(passenger)) {
            "The passenger moved to the seat of the driver"
        }

        driver.startRiding(buggy, true)

        checkThat(buggy.controllingPassenger === driver) {
            "The driver did not get the free seat back"
        }

        driver.stopRiding()
        passenger.stopRiding()

        val car = helper.placeVehicle(ARMORED_CAR)

        driver.startRiding(car, true)
        passenger.startRiding(car, true)

        checkThat(!GunRules.canShoot(driver) && !GunRules.canShoot(passenger)) {
            "Somebody shoots through the armor"
        }

        driver.leave()
        passenger.leave()
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun lavaDamagesTheBodyWithoutTheSoundOfAHit(helper: GameTestHelper) {
        val buggy = helper.placeVehicle(BUGGY)
        val isStruck = buggy.hurt(helper.level.damageSources().lava(), 4.0f)

        checkThat(!isStruck && buggy.partHealth.fraction(VehiclePartOptions.BODY) < 1.0) {
            "Lava counts as a hit: $isStruck, body at ${buggy.partHealth.fraction(VehiclePartOptions.BODY)}"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun wrenchAndPlatesRepairAVehicle(helper: GameTestHelper) {
        val buggy = helper.placeVehicle(BUGGY)
        val player = helper.makeMockSurvivalPlayer()
        val engine = Eln2Vehicles.BUGGY_OPTIONS.vehicle.parts.first { it.id == VehiclePartOptions.ENGINE }

        buggy.damagePart(VehiclePartOptions.ENGINE, 1000.0)
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Eln2Tools.WRENCH.get()))
        buggy.interact(player, InteractionHand.MAIN_HAND)

        checkThat(buggy.isBroken) {
            "The buggy was repaired without material"
        }

        player.inventory.setItem(9, ItemStack(Eln2Ingredients.STEEL_PLATE.get(), 5))
        buggy.interact(player, InteractionHand.MAIN_HAND)

        checkThat(!buggy.isBroken && player.inventory.countItem(Eln2Ingredients.STEEL_PLATE.get()) == 4) {
            "The repair did not work"
        }

        checkClose(
            VehicleEntity.REPAIR_HEALTH / engine.health, buggy.partHealth.condition, 1e-3, "Condition after one plate"
        )

        repeat(4) {
            buggy.interact(player, InteractionHand.MAIN_HAND)
        }

        checkThat(!buggy.partHealth.isDamaged && player.inventory.countItem(Eln2Ingredients.STEEL_PLATE.get()) == 3) {
            "The buggy is at ${buggy.partHealth.condition}, or the repair used up too many plates"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun damageIsSavedAndLeaksFuel(helper: GameTestHelper) {
        val buggy = helper.placeVehicle(BUGGY)

        buggy.damagePart(VehiclePartOptions.FUEL_TANK, 30.0)
        buggy.damagePart(VehiclePartOptions.WHEEL_FRONT_LEFT, 100.0)
        buggy.setIgnition(true)
        buggy.setHeadlights(true)

        val restored = checkNotNull(BUGGY.create(helper.level))

        restored.load(buggy.saveWithoutId(CompoundTag()))

        checkClose(0.25, restored.partHealth.fraction(VehiclePartOptions.FUEL_TANK), 1e-3, "Restored fuel tank")

        checkThat(restored.isIgnitionOn && restored.areHeadlightsOn && restored.flatTires == 1) {
            "The restored buggy lost a switch or a flat tire"
        }

        checkThat(VehicleItem.PARTS in checkNotNull(buggy.createItem().tag)) {
            "The item has lost the damage"
        }

        val old = checkNotNull(BUGGY.create(helper.level))

        old.load(CompoundTag().also { it.put(VehicleItem.FUEL, buggy.saveFuel()) })

        checkThat(!old.partHealth.isDamaged && !old.isIgnitionOn && old.tank.fluidAmount == 1000) {
            "A buggy from before the damage system does not load"
        }

        buggy.setIgnition(false)

        helper.startSequence()
            .thenExecuteAfter(45) {
                checkThat(buggy.tank.fluidAmount in 950..985) {
                    "The leaking tank has ${buggy.tank.fluidAmount} mB left"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun tiltedPlatesStandWhereTheModelShowsThem(helper: GameTestHelper) {
        val tilts = Direction.Axis.entries.associateWith { ColliderRotation(it, 90.0, Vec3.ZERO) }

        fun check(axis: Direction.Axis, start: Vec3, expected: Vec3) {
            val turned = tilts.getValue(axis).transform(start)

            checkClose(0.0, turned.distanceTo(expected), 1e-9, "Turn of $start about $axis")
        }

        check(Direction.Axis.X, Vec3(0.0, 1.0, 0.0), Vec3(0.0, 0.0, 1.0))
        check(Direction.Axis.Y, Vec3(0.0, 0.0, 1.0), Vec3(1.0, 0.0, 0.0))
        check(Direction.Axis.Z, Vec3(1.0, 0.0, 0.0), Vec3(0.0, 1.0, 0.0))

        VEHICLES.forEach { options ->
            VehicleColliders.of(options.id).forEach { collider ->
                val center = collider.low.lerp(collider.high, 0.5)
                val position = collider.rotation?.transform(center) ?: center

                Direction.entries.forEach {
                    val start = position.add(Vec3.atLowerCornerOf(it.normal).scale(8.0))

                    checkThat(collider.clip(start, position) != null) {
                        "A shot from $it misses ${collider.name} of ${options.id}"
                    }
                }
            }
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun shotsFromTheFrontHitTheWindshield(helper: GameTestHelper) {
        val car = helper.placeVehicle(ARMORED_CAR, EAST_YAW)
        val pose = car.restPose()

        listOf(-0.3, 0.1, 0.4).forEach { side ->
            val start = car.toWorld(pose.transform(Vec3(side, 2.0, 6.0)))
            val end = car.toWorld(pose.transform(Vec3(side, 1.76, -1.96)))

            car.findSurfaces(start, end).first().strike(createStrike(StrikeOutcome.Stopped, 1.0))

            val mark = car.marks.all.last()

            checkThat(mark.isCracked && mark.point.position.z > 0.5) {
                "The shot at $side hits ${mark.point.position}, cracked: ${mark.isCracked}"
            }
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun shotsLeaveMarksUntilTheRepair(helper: GameTestHelper) {
        val car = helper.placeVehicle(ARMORED_CAR, EAST_YAW)
        val pose = car.restPose()
        val start = car.toWorld(pose.transform(Vec3(4.0, 1.0, -0.2)))
        val end = car.toWorld(pose.transform(Vec3(-4.0, 1.0, -0.2)))
        val dent = createStrike(StrikeOutcome.Stopped, 100.0)
        val outside = car.findSurfaces(start, end).first()

        outside.strike(dent)
        checkThat(car.marks.all.size == 1) { "A dent leaves ${car.marks.all.size} marks" }
        outside.strike(PIERCING_STRIKE)
        checkThat(car.marks.all.size == 3) { "A dent and a hole leave ${car.marks.all.size} marks" }

        val (_, entry, exit) = car.marks.all
        val thickness = entry.point.position.distanceTo(exit.point.position)

        checkThat(entry.point.normal.dot(exit.point.normal) < -0.99 && thickness in 0.01..0.4) {
            "The hole is $thickness m long, from ${entry.point.normal} to ${exit.point.normal}"
        }

        checkClose(
            0.0,
            car.toWorld(pose.transform(entry.point.position)).distanceTo(outside.position),
            0.01,
            "Distance between the hit and its mark"
        )

        val restored = checkNotNull(ARMORED_CAR.create(helper.level))

        restored.load(car.saveWithoutId(CompoundTag()))

        val copy = restored.marks.all[1]

        checkThat(restored.marks.all.size == 3 && copy.outcome == StrikeOutcome.Pierced && !copy.isCracked) {
            "The marks were not saved"
        }

        checkClose(0.0, copy.point.position.distanceTo(entry.point.position), 0.002, "Shift of a saved mark")

        repeat(VehicleMarks.MAXIMUM_MARKS) {
            outside.strike(PIERCING_STRIKE)
        }

        checkThat(car.marks.all.size == VehicleMarks.MAXIMUM_MARKS) { "The car has ${car.marks.all.size} marks" }

        val player = helper.makeMockSurvivalPlayer()

        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Eln2Tools.WRENCH.get()))
        player.inventory.setItem(9, ItemStack(Eln2Ingredients.STEEL_PLATE.get(), 64))

        repeat(64) {
            car.interact(player, InteractionHand.MAIN_HAND)
        }

        checkThat(!car.partHealth.isDamaged && car.marks.all.isEmpty()) {
            "The repaired car has ${car.marks.all.size} marks"
        }

        helper.succeed()
    }

    private fun ServerPlayer.lookAtVehicle(vehicle: VehicleEntity, point: Vec3) =
        lookAt(EntityAnchorArgument.Anchor.EYES, vehicle.toWorld(vehicle.restPose().transform(point)))

    @GameTest(template = ARENA)
    @JvmStatic
    fun platesAreBoltedOnWhereThePlayerLooks(helper: GameTestHelper) {
        val buggy = helper.placeVehicle(BUGGY)
        val player = helper.placeServerPlayer(helper.arenaPlayerPosition())
        val mass = Eln2Vehicles.BUGGY_OPTIONS.mass

        player.setGameMode(GameType.SURVIVAL)

        Direction.Plane.HORIZONTAL.forEach { side ->
            val slot = buggy.armor.options.slots.first { it.facing == side }
            val outside = Vec3.atLowerCornerOf(side.normal).scale(3.0)
            val position = buggy.toWorld(slot.center.add(outside))

            player.moveTo(position.x, buggy.y, position.z)
            player.lookAtVehicle(buggy, slot.center)
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Eln2Ingredients.STEEL_PLATE.get(), 3))
            buggy.interact(player, InteractionHand.MAIN_HAND)

            checkThat(buggy.armor.mounted.none { it.slot == slot } && player.mainHandItem.count == 3) {
                "Three plates are enough for the ${slot.id}"
            }

            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Eln2Ingredients.STEEL_PLATE.get(), 5))
            buggy.interact(player, InteractionHand.MAIN_HAND)

            checkThat(buggy.armor.mounted.any { it.slot == slot } && player.mainHandItem.count == 1) {
                "The plates for the ${slot.id} are on ${buggy.armor.mounted.map { it.slot.id }}"
            }
        }

        checkThat(!buggy.armor.mass > 0.02 * !mass && !buggy.armor.mass < 0.2 * !mass) {
            "The plates have a mass of ${buggy.armor.mass}"
        }

        val restored = checkNotNull(BUGGY.create(helper.level))

        restored.load(buggy.saveWithoutId(CompoundTag()))

        checkThat(restored.armor.mounted.size == 4 && VehicleItem.ARMOR in checkNotNull(buggy.createItem().tag)) {
            "The plates were not saved"
        }

        player.inventory.clearContent()
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Eln2Tools.SCREWDRIVER.get()))

        repeat(5) {
            buggy.interact(player, InteractionHand.MAIN_HAND)
        }

        checkThat(
            buggy.armor.mounted.isEmpty() && player.inventory.countItem(Eln2Ingredients.STEEL_PLATE.get()) == 16
        ) {
            "The screwdriver leaves ${buggy.armor.mounted.size} plates"
        }

        player.leave()
        helper.succeed()
    }

    private fun GameTestHelper.arenaPlayerPosition() = arenaPosition(8, 14)

    @GameTest(template = ARENA)
    @JvmStatic
    fun addedPlatesTakeTheShotUntilTheyShatter(helper: GameTestHelper) {
        val buggy = helper.placeVehicle(BUGGY)
        val pose = buggy.restPose()
        val slot = buggy.armor.options.slots.first { it.facing == Direction.NORTH }
        val start = buggy.toWorld(pose.transform(slot.center.add(0.0, 0.0, -4.0)))
        val end = buggy.toWorld(pose.transform(slot.center.add(0.0, 0.0, 1.0)))
        val dent = createStrike(StrikeOutcome.Stopped, 20.0)

        buggy.armor.mount(slot, ItemStack(Eln2Ingredients.BORON_CARBIDE_PLATE.get(), 4))

        val (plate, engine) = buggy.findSurfaces(start, end)
        val direction = end.subtract(start)

        checkThat(plate.plate.material == ArmorMaterial.BoronCarbide && engine.plate.material == ArmorMaterial.Steel) {
            "The shot hits ${plate.plate.material} and then ${engine.plate.material}"
        }

        checkClose(9.0, 1000.0 * !plate.plate.effectiveThickness(direction), 0.1, "Steel thickness of the new plate")

        plate.strike(dent)

        val weakened = buggy.findSurfaces(start, end).first()

        checkClose(
            9.0 * ArmorMaterial.BoronCarbide.strengthAfter(1),
            1000.0 * !weakened.plate.effectiveThickness(direction),
            0.1,
            "Steel thickness of the cracked plate"
        )

        checkThat(!buggy.partHealth.isDamaged && buggy.marks.all.single().isCracked) {
            "The plate did not take the shot"
        }

        repeat(8) {
            buggy.findSurfaces(start, end).first().strike(dent)
        }

        checkThat(buggy.armor.mounted.isEmpty() && buggy.partHealth.isDamaged) {
            "The plate never shatters"
        }

        checkThat(buggy.marks.all.none { it.isCracked }) {
            "The cracks of the shattered plate are still there"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun damagedEnginesAreWeaker(helper: GameTestHelper) {
        fun speedAfter(seconds: Int, condition: Double): Double {
            var speed = 0.0

            repeat(seconds * 20) {
                speed = Eln2Vehicles.BUGGY_OPTIONS.nextSpeed(
                    RoadSurface.Hard, speed, 1.0, true, 0.05, engineCondition = condition
                )
            }

            return speed
        }

        val healthy = speedAfter(8, 1.0)
        val failing = speedAfter(8, 0.1)

        checkThat(failing > 3.0 && failing < 0.75 * healthy) {
            "The buggy reaches $healthy m/s, and $failing m/s with a failing engine"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun flatTiresAndWeightSlowACarDown(helper: GameTestHelper) {
        fun topSpeed(options: CarOptions, flatTires: Int): Double {
            var speed = 0.0

            repeat(6000) {
                speed = options.nextSpeed(RoadSurface.Hard, speed, 1.0, true, 0.05, flatTires)
            }

            return speed
        }

        val buggy = topSpeed(Eln2Vehicles.BUGGY_OPTIONS, 0)
        val limping = topSpeed(Eln2Vehicles.BUGGY_OPTIONS, 2)
        val armoredCar = topSpeed(Eln2Vehicles.ARMORED_CAR_OPTIONS, 0)

        checkThat(limping < 0.8 * buggy && limping > 5.0) {
            "The buggy drives $limping m/s with two flat tires and $buggy m/s without"
        }

        checkThat(armoredCar < buggy && armoredCar > 10.0) {
            "The armored car drives $armoredCar m/s, the buggy $buggy m/s"
        }

        helper.succeed()
    }
}
