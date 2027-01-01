package org.eln2.mc.gametest.showcase

import net.minecraft.client.CameraType
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.Holder
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.damagesource.DamageType
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.GameType
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.LeavesBlock
import net.minecraft.world.level.block.RotatedPillarBlock
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.level.material.Fluids
import net.minecraft.world.phys.Vec3
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import org.eln2.mc.client.guns.GunClient
import org.eln2.mc.client.vehicles.DashboardScreen
import org.eln2.mc.client.vehicles.VehicleEngineSound
import org.eln2.mc.common.blocks.BlockRegistry
import org.eln2.mc.common.content.fluid.FluidContainerBlock
import org.eln2.mc.common.content.fluid.FluidContainerBlockEntity
import org.eln2.mc.common.content.fluid.FluidContainerItem
import org.eln2.mc.common.content.guns.GunItem
import org.eln2.mc.common.content.guns.GunProjectiles
import org.eln2.mc.common.content.guns.GunShot
import org.eln2.mc.common.content.guns.Gunner
import org.eln2.mc.common.content.guns.GunnerReference
import org.eln2.mc.common.content.guns.MachineDamageSource
import org.eln2.mc.common.content.modules.Eln2Firearms
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.modules.Eln2ThinFilms
import org.eln2.mc.common.content.modules.Eln2Tools
import org.eln2.mc.common.content.modules.Eln2Vehicles
import org.eln2.mc.common.content.processing.FillingStationBlockEntity
import org.eln2.mc.common.content.vehicles.CarEntity
import org.eln2.mc.common.content.vehicles.CarOptions
import org.eln2.mc.common.content.vehicles.HelicopterEntity
import org.eln2.mc.common.content.vehicles.MotorbikeEntity
import org.eln2.mc.common.content.vehicles.VehicleControls
import org.eln2.mc.common.content.vehicles.VehicleEntity
import org.eln2.mc.common.content.vehicles.VehiclePartOptions
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.gametest.MachinePorts
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin

object VehicleScenes {
    private class SteeredCar(type: EntityType<CarEntity>, level: Level, options: CarOptions) :
        CarEntity(type, level, options, { Eln2Vehicles.BUGGY_ITEM.get() })
    {
        override fun readControls() = VehicleControls(0.0, 1.0)
    }

    @Volatile
    private var isDriving = false

    private fun sit(minecraft: Minecraft, camera: CameraType) {
        isDriving = true
        minecraft.setScreen(null)
        minecraft.options.hideGui = false
        minecraft.options.cameraType = camera
    }

    private fun openDashboard(minecraft: Minecraft) {
        val vehicle = checkNotNull(minecraft.player?.vehicle as? VehicleEntity) {
            "The player is not driving"
        }

        check(VehicleEngineSound(vehicle).isRelative) {
            "The engine of the own vehicle has a direction"
        }

        minecraft.setScreen(DashboardScreen(vehicle))
    }

    private fun getOut(minecraft: Minecraft) {
        isDriving = false
        minecraft.setScreen(null)
        minecraft.options.hideGui = true
        minecraft.options.cameraType = CameraType.FIRST_PERSON
    }

    private fun SceneBuilder.place(car: CarEntity, x: Double, z: Double, isOn: Boolean): CarEntity {
        val corner = Vec3.atLowerCornerOf(position(0, 0, 0))

        car.moveTo(corner.x + x, corner.y, corner.z + z, 0.0f, 0.0f)
        car.tank.fill(FluidStack(Eln2ForgeFluids.DIESEL.get(), 1400), IFluidHandler.FluidAction.EXECUTE)
        car.setIgnition(isOn)
        car.setHeadlights(isOn)
        level.addFreshEntity(car)

        return car
    }

    private val VEHICLES = Scene(
        "vehicles",
        listOf(
            Shot("steering", Vec3(1.4, 1.7, 9.6), Vec3(3.6, 0.5, 6.0), 60),
            Shot("steering_joint", Vec3(4.0, 0.2, 7.7), Vec3(4.8, 0.38, 6.0), 10),
            Shot("broken_glass", Vec3(15.9, 2.4, 10.4), Vec3(16.9, 1.7, 7.4), 10),
            Shot("armored_front", Vec3(6.4, 3.4, 13.4), Vec3(10.0, 1.0, 6.0), 10),
            Shot("armored_side", Vec3(3.6, 1.8, 3.0), Vec3(10.0, 1.1, 6.0), 10),
            Shot("armored_rear", Vec3(13.6, 3.0, -0.6), Vec3(10.0, 1.1, 6.0), 10),
            Shot("damaged", Vec3(13.2, 2.8, 12.6), Vec3(17.0, 1.0, 6.0), 10),
            Shot("driver", Vec3(10.0, 2.0, 0.0), Vec3(10.0, 1.6, 20.0), 30) { sit(it, CameraType.FIRST_PERSON) },
            Shot("behind", Vec3(10.0, 2.0, 0.0), Vec3(10.0, 1.6, 20.0), 10) { sit(it, CameraType.THIRD_PERSON_BACK) },
            Shot("dashboard", Vec3(10.0, 2.0, 0.0), Vec3(10.0, 1.6, 20.0), 10) {
                sit(it, CameraType.FIRST_PERSON)
                openDashboard(it)
            },
            Shot("parked", Vec3(4.0, 5.0, 14.0), Vec3(10.0, 1.0, 5.0), 20, ::getOut)
        )
    ) {
        floor(21, 40)
        isDriving = false

        place(SteeredCar(Eln2Vehicles.BUGGY_ENTITY.get(), level, Eln2Vehicles.BUGGY_OPTIONS), 4.0, 5.0, false)

        val armoredCar = place(checkNotNull(Eln2Vehicles.ARMORED_CAR_ENTITY.get().create(level)), 10.0, 6.0, true)
        val damaged = place(checkNotNull(Eln2Vehicles.ARMORED_CAR_ENTITY.get().create(level)), 17.0, 6.0, false)

        armoredCar.damagePart(VehiclePartOptions.ENGINE, 45.0)
        armoredCar.damagePart(VehiclePartOptions.WHEEL_REAR_LEFT, 50.0)

        listOf(
            VehiclePartOptions.WINDOWS, VehiclePartOptions.ENGINE, VehiclePartOptions.WHEEL_FRONT_RIGHT,
            VehiclePartOptions.WHEEL_REAR_RIGHT
        ).forEach {
            damaged.damagePart(it, 1000.0)
        }

        return@Scene {
            if (isDriving && player.vehicle == null) {
                player.setGameMode(GameType.CREATIVE)
                player.startRiding(armoredCar, true)
            }

            if (!isDriving && player.vehicle != null) {
                player.stopRiding()
                player.setGameMode(GameType.SPECTATOR)
            }
        }
    }

    private fun holdRailgun(minecraft: Minecraft) {
        minecraft.setScreen(null)
        minecraft.options.cameraType = CameraType.FIRST_PERSON
        GunClient.pullTrigger(checkNotNull(minecraft.player), Eln2Tools.RAILGUN.get())
    }

    private val HEADLIGHTS = Scene(
        "headlights",
        listOf(
            Shot("buggy", Vec3(7.6, 1.7, 11.0), Vec3(4.5, 0.7, 7.0), 60),
            Shot("buggy_front", Vec3(4.0, 1.4, 12.5), Vec3(4.0, 0.7, 7.0), 10),
            Shot("armored_car", Vec3(17.6, 2.4, 13.0), Vec3(13.4, 0.9, 8.0), 10),
            Shot("above", Vec3(9.0, 9.0, 2.0), Vec3(9.0, 0.0, 13.0), 10),
            Shot("railgun_charging", Vec3(5.6, 1.62, 11.0), Vec3(4.0, 1.2, 6.0), 8, ::holdRailgun),
            Shot("railgun_charged", Vec3(5.6, 1.62, 11.0), Vec3(4.0, 1.2, 6.0), 6)
        )
    ) {
        floor(21, 40)
        level.dayTime = 18000L

        place(checkNotNull(Eln2Vehicles.BUGGY_ENTITY.get().create(level)), 4.0, 5.0, true)
        place(checkNotNull(Eln2Vehicles.ARMORED_CAR_ENTITY.get().create(level)), 13.0, 5.0, true)

        val railgun = Eln2Tools.RAILGUN.get()

        player.setGameMode(GameType.CREATIVE)
        player.setItemInHand(
            InteractionHand.MAIN_HAND,
            ItemStack(railgun).also { railgun.setEnergy(it, !railgun.storeCapacity) }
        )

        return@Scene { }
    }

    class HiddenGunner(override val level: ServerLevel, override val origin: Vec3) : Gunner {
        override val velocity: Vec3 get() = Vec3.ZERO
        override val reference = GunnerReference.Mount(BlockPos.containing(origin))
        override val player get() = null
        override fun owns(entity: Entity) = false
        override fun tryAlert(interval: Int) = false

        override fun createDamageSource(type: Holder<DamageType>) =
            MachineDamageSource(type, Component.literal("showcase"))
    }

    private val BULLET_HOLES = Scene(
        "bullet_holes",
        listOf(
            Shot("armored_side", Vec3(5.4, 2.0, 7.4), Vec3(9.2, 1.2, 6.0), 60),
            Shot("armored_close", Vec3(7.2, 1.6, 6.8), Vec3(9.0, 1.2, 5.8), 10),
            Shot("armored_glass", Vec3(9.4, 2.4, 10.4), Vec3(10.0, 1.7, 7.4), 10),
            Shot("armored_exit", Vec3(14.2, 2.0, 7.2), Vec3(10.8, 1.2, 6.0), 10),
            Shot("buggy", Vec3(2.8, 2.2, 8.6), Vec3(3.9, 0.6, 6.0), 10)
        )
    ) {
        floor(21, 40)

        val corner = Vec3.atLowerCornerOf(position(0, 0, 0))

        place(checkNotNull(Eln2Vehicles.BUGGY_ENTITY.get().create(level)), 4.0, 5.0, false)
        place(checkNotNull(Eln2Vehicles.ARMORED_CAR_ENTITY.get().create(level)), 10.0, 6.0, false)

        fun shoot(gun: GunItem, ammunition: Item, start: Vec3, target: Vec3) {
            val gunner = HiddenGunner(level, corner.add(start))

            GunProjectiles.launch(gunner, GunShot(gun, ammunition), target.subtract(start).normalize())
        }

        val rifle = Eln2Firearms.AUTOMATIC_RIFLE.get()
        val sniperRifle = Eln2Firearms.SNIPER_RIFLE.get()
        val ball = Eln2Firearms.RIFLE_CARTRIDGE.get()
        val hardCore = Eln2Firearms.ARMOR_PIERCING_HEAVY_CARTRIDGE.get()
        val sabot = Eln2Tools.TUNGSTEN_SABOT.get()
        var ticks = 0

        return@Scene {
            ticks++

            if (ticks in 20..29) {
                val shift = 0.16 * (ticks - 24)

                shoot(rifle, ball, Vec3(5.6, 1.4, 6.0 + shift), Vec3(9.0, 1.0 + 0.3 * sin(9.0 * shift), 6.0 + shift))
                shoot(rifle, ball, Vec3(3.0, 1.6, 9.5), Vec3(4.0 + 0.7 * shift, 0.7, 6.2))
            }

            when (ticks) {
                30 -> shoot(sniperRifle, hardCore, Vec3(5.6, 1.4, 6.4), Vec3(9.0, 1.45, 6.3))
                31 -> shoot(sniperRifle, hardCore, Vec3(5.6, 1.4, 5.4), Vec3(9.0, 1.3, 5.2))
                32 -> shoot(Eln2Tools.RAILGUN.get(), sabot, Vec3(5.6, 1.4, 5.8), Vec3(9.0, 1.2, 5.6))
                33 -> shoot(rifle, ball, Vec3(9.7, 2.0, 12.0), Vec3(9.7, 1.85, 7.0))
                34 -> shoot(rifle, ball, Vec3(10.4, 2.0, 12.0), Vec3(10.4, 1.8, 7.0))
                35 -> shoot(sniperRifle, hardCore, Vec3(10.1, 2.0, 12.0), Vec3(10.1, 1.9, 7.0))
            }
        }
    }

    private val ADDED_PLATES = Scene(
        "added_plates",
        listOf(
            Shot("buggy_front", Vec3(1.4, 2.0, 9.0), Vec3(4.0, 0.7, 5.4), 60),
            Shot("buggy_rear", Vec3(6.6, 2.0, 1.6), Vec3(4.0, 0.7, 4.6), 10),
            Shot("armored_front", Vec3(7.0, 2.2, 10.4), Vec3(10.0, 1.0, 6.4), 10),
            Shot("armored_rear", Vec3(13.0, 1.6, 1.6), Vec3(10.0, 1.0, 5.4), 10),
            Shot("armored_side", Vec3(6.4, 1.6, 5.2), Vec3(9.0, 1.2, 5.6), 10)
        )
    ) {
        floor(21, 40)

        val buggy = place(checkNotNull(Eln2Vehicles.BUGGY_ENTITY.get().create(level)), 4.0, 5.0, false)
        val armoredCar = place(checkNotNull(Eln2Vehicles.ARMORED_CAR_ENTITY.get().create(level)), 10.0, 6.0, false)

        fun plate(car: CarEntity, vararg plates: Item) {
            val tag = CompoundTag()

            car.armor.options.slots.zip(plates).forEach { (slot, plate) ->
                tag.put(slot.id, ItemStack(plate, Eln2Vehicles.PLATES_PER_ARMOR_SLOT).save(CompoundTag()))
            }

            car.loadArmor(tag)
        }

        plate(
            buggy, Eln2Ingredients.STEEL_PLATE.get(), Eln2Ingredients.ALUMINA_PLATE.get(),
            Eln2Ingredients.STEEL_PLATE.get(), Eln2Ingredients.BORON_CARBIDE_PLATE.get()
        )

        plate(
            armoredCar, Eln2Ingredients.SILICON_CARBIDE_PLATE.get(), Eln2Ingredients.STEEL_PLATE.get(),
            Eln2Ingredients.BORON_CARBIDE_PLATE.get(), Eln2Ingredients.STEEL_PLATE.get()
        )

        val corner = Vec3.atLowerCornerOf(position(0, 0, 0))
        val shot = GunShot(Eln2Firearms.AUTOMATIC_RIFLE.get(), Eln2Firearms.RIFLE_CARTRIDGE.get())
        var ticks = 0

        return@Scene {
            ticks++

            if (ticks == 25) {
                val start = Vec3(5.6, 1.4, 5.5)
                val direction = Vec3(9.0, 1.3, 5.5).subtract(start).normalize()

                GunProjectiles.launch(HiddenGunner(level, corner.add(start)), shot, direction)
            }
        }
    }

    private val BURNING_METAL = Scene(
        "burning_metal",
        listOf(
            Shot("entry", Vec3(5.8, 2.0, 8.4), Vec3(9.0, 1.2, 6.0), 60),
            Shot("exit", Vec3(14.4, 2.2, 8.4), Vec3(11.0, 1.2, 6.0), 12),
            Shot("ground", Vec3(12.0, 2.6, 13.0), Vec3(15.0, 0.4, 6.0), 12)
        )
    ) {
        floor(21, 40)

        place(checkNotNull(Eln2Vehicles.ARMORED_CAR_ENTITY.get().create(level)), 10.0, 6.0, false)

        val corner = Vec3.atLowerCornerOf(position(0, 0, 0))
        val shot = GunShot(Eln2Firearms.SNIPER_RIFLE.get(), Eln2Firearms.DEPLETED_URANIUM_CARTRIDGE.get())
        var ticks = 0

        return@Scene {
            ticks++

            if (ticks > 20 && ticks % 6 == 0) {
                val start = Vec3(4.0, 1.7, 6.3)
                val direction = Vec3(9.0, 1.3, 6.1).subtract(start).normalize()

                GunProjectiles.launch(HiddenGunner(level, corner.add(start)), shot, direction)
            }
        }
    }

    private val HELICOPTER = Scene(
        "helicopter",
        listOf(
            Shot("front", Vec3(4.4, 3.2, 17.4), Vec3(9.0, 1.6, 9.0), 60),
            Shot("side", Vec3(0.6, 2.2, 8.0), Vec3(9.0, 1.6, 7.4), 10),
            Shot("rear", Vec3(14.0, 4.6, 0.0), Vec3(8.6, 1.4, 7.8), 10),
            Shot("close", Vec3(5.6, 2.0, 12.2), Vec3(9.0, 1.4, 9.8), 10),
            Shot("flying", Vec3(11.0, 2.0, 18.0), Vec3(17.0, 9.0, 9.0), 10),
            Shot("pilot", Vec3(9.0, 2.0, 0.0), Vec3(9.0, 1.6, 40.0), 20) { sit(it, CameraType.FIRST_PERSON) },
            Shot("behind", Vec3(9.0, 2.0, 0.0), Vec3(9.0, 1.6, 40.0), 10) { sit(it, CameraType.THIRD_PERSON_BACK) },
            Shot("dashboard", Vec3(9.0, 2.0, 0.0), Vec3(9.0, 1.6, 40.0), 10) {
                sit(it, CameraType.FIRST_PERSON)
                openDashboard(it)
            },
            Shot("parked", Vec3(4.0, 5.0, 18.0), Vec3(10.0, 1.0, 5.0), 10, ::getOut)
        )
    ) {
        floor(21, 40)
        isDriving = false

        val corner = Vec3.atLowerCornerOf(position(0, 0, 0))

        fun placeHelicopter(x: Double, height: Double, yaw: Float): HelicopterEntity {
            val helicopter = checkNotNull(Eln2Vehicles.HELICOPTER_ENTITY.get().create(level))

            helicopter.moveTo(corner.x + x, corner.y + height, corner.z + 8.0, yaw, 0.0f)
            helicopter.tank.fill(FluidStack(Eln2ForgeFluids.KEROSENE.get(), 9000), IFluidHandler.FluidAction.EXECUTE)
            level.addFreshEntity(helicopter)

            return helicopter
        }

        val parked = placeHelicopter(9.0, 0.0, 0.0f)
        val flying = placeHelicopter(18.0, 16.0, 30.0f)

        flying.setIgnition(true)
        flying.setHeadlights(true)

        return@Scene {
            if (isDriving && player.vehicle == null) {
                player.setGameMode(GameType.CREATIVE)
                player.startRiding(parked, true)
                parked.setIgnition(true)
            }

            if (!isDriving && player.vehicle != null) {
                player.stopRiding()
                player.setGameMode(GameType.SPECTATOR)
            }
        }
    }

    private fun hold(minecraft: Minecraft, vararg keys: KeyMapping) {
        val options = minecraft.options

        listOf(options.keyJump, options.keySprint, options.keyUp, options.keyLeft).forEach {
            it.isDown = it in keys
        }
    }

    private fun checkFlight(minecraft: Minecraft, isExpected: (HelicopterEntity) -> Boolean) {
        val helicopter = checkNotNull(minecraft.player?.vehicle as? HelicopterEntity) {
            "The player is not in the helicopter"
        }

        val server = checkNotNull(minecraft.singleplayerServer?.getLevel(helicopter.level().dimension()))
        val original = checkNotNull(server.getEntity(helicopter.id) as? HelicopterEntity)
        val distance = original.position().distanceTo(helicopter.position())

        println(
            "Flight: ${helicopter.flight}, height ${helicopter.y}, $distance m from the server, " +
                "condition ${original.partHealth.condition}, fuel ${original.fuelLevel}"
        )

        check(distance < MAXIMUM_LAG && !original.partHealth.isDamaged && isExpected(helicopter)) {
            "The helicopter does not fly as expected"
        }
    }

    private const val MAXIMUM_LAG = 5.0

    private val FLIGHT = Scene(
        "flight",
        listOf(
            Shot("climbing", Vec3(9.0, 2.0, 0.0), Vec3(9.0, 1.6, 40.0), 70) {
                sit(it, CameraType.THIRD_PERSON_BACK)
                hold(it, it.options.keyJump)
            },
            Shot("cruising", Vec3(9.0, 2.0, 0.0), Vec3(9.0, 1.6, 40.0), 70) { minecraft ->
                checkFlight(minecraft) { it.flight.verticalSpeed > 6.0 }
                hold(minecraft, minecraft.options.keyUp)
            },
            Shot("turning", Vec3(9.0, 2.0, 0.0), Vec3(9.0, 1.6, 40.0), 25) { minecraft ->
                checkFlight(minecraft) { it.flight.forwardSpeed > 8.0 && it.flight.pitch < -0.2 }
                hold(minecraft, minecraft.options.keyUp, minecraft.options.keyLeft)
            },
            Shot("cockpit", Vec3(9.0, 2.0, 0.0), Vec3(9.0, 1.6, 40.0), 6) { sit(it, CameraType.FIRST_PERSON) },
            Shot("hovering", Vec3(9.0, 2.0, 0.0), Vec3(9.0, 1.6, 40.0), 200) { minecraft ->
                checkFlight(minecraft) { it.flight.yawRate > 0.5 && it.flight.roll < -0.1 }
                sit(minecraft, CameraType.THIRD_PERSON_BACK)
                hold(minecraft)
            },
            Shot("landing", Vec3(9.0, 2.0, 0.0), Vec3(9.0, 1.6, 40.0), 200) { minecraft ->
                checkFlight(minecraft) { abs(it.flight.forwardSpeed) < 3.0 && abs(it.flight.verticalSpeed) < 0.5 }
                hold(minecraft, minecraft.options.keySprint)
            },
            Shot("parked", Vec3(9.0, 2.0, 0.0), Vec3(9.0, 1.6, 40.0), 40) { minecraft ->
                checkFlight(minecraft) { it.onGround() }
                hold(minecraft, minecraft.options.keyUp)
            },
            Shot("landed", Vec3(9.0, 2.0, 0.0), Vec3(9.0, 1.6, 40.0), 10) { minecraft ->
                checkFlight(minecraft) { it.onGround() && it.flight.forwardSpeed == 0.0 }
                hold(minecraft)
                getOut(minecraft)
            }
        )
    ) {
        floor(21, 40)
        isDriving = false

        val corner = Vec3.atLowerCornerOf(position(0, 0, 0))
        val helicopter = checkNotNull(Eln2Vehicles.HELICOPTER_ENTITY.get().create(level))

        helicopter.moveTo(corner.x + 9.0, corner.y, corner.z + 8.0, 0.0f, 0.0f)
        helicopter.tank.fill(FluidStack(Eln2ForgeFluids.KEROSENE.get(), 9000), IFluidHandler.FluidAction.EXECUTE)
        helicopter.setIgnition(true)
        level.addFreshEntity(helicopter)

        return@Scene {
            if (isDriving && player.vehicle == null) {
                player.setGameMode(GameType.SURVIVAL)
                player.startRiding(helicopter, true)
            }

            if (!isDriving && player.vehicle != null) {
                player.stopRiding()
                player.setGameMode(GameType.SPECTATOR)
            }
        }
    }

    @Volatile
    private var isRaining = false

    private val GLASS_AND_WATER = Scene(
        "glass_and_water",
        listOf(
            Shot("helicopter_window", Vec3(1.6, 2.6, 5.4), Vec3(7.4, 1.6, 13.0), 60),
            Shot("car_window", Vec3(19.4, 2.2, 4.6), Vec3(14.0, 1.2, 11.0), 10),
            Shot("machine", Vec3(20.6, 2.6, 4.0), Vec3(19.4, 1.2, 14.0), 10),
            Shot("sunken", Vec3(8.0, 5.0, 13.0), Vec3(12.0, -1.0, 18.0), 10),
            Shot("from_the_water", Vec3(6.0, -0.9, 15.0), Vec3(6.6, 1.6, 8.0), 10),
            Shot("pilot", Vec3(6.0, 2.0, 0.0), Vec3(6.0, 1.2, 20.0), 30) { sit(it, CameraType.FIRST_PERSON) },
            Shot("pilot_in_rain", Vec3(6.0, 2.0, 0.0), Vec3(6.0, 1.6, 20.0), 130) { isRaining = true },
            Shot("shore", Vec3(-3.0, 6.0, 1.0), Vec3(9.0, 0.0, 14.0), 10, ::getOut)
        )
    ) {
        floor(24, 11)
        isDriving = false
        isRaining = false

        for (x in -12..36) {
            for (z in 11..44) {
                val ground = if ((x + z) % 4 == 0) Blocks.ORANGE_CONCRETE else Blocks.SAND

                level.setBlockAndUpdate(position(x, -3, z), ground.defaultBlockState())
                level.setBlockAndUpdate(position(x, -2, z), Blocks.WATER.defaultBlockState())
                level.setBlockAndUpdate(position(x, -1, z), Blocks.WATER.defaultBlockState())
            }
        }

        bigBlock(19, 9, Eln2ThinFilms.COATING_CHAMBER_BLOCK_ITEM.get())
        place(checkNotNull(Eln2Vehicles.ARMORED_CAR_ENTITY.get().create(level)), 14.0, 6.0, false)

        val corner = Vec3.atLowerCornerOf(position(0, 0, 0))
        val helicopter = checkNotNull(Eln2Vehicles.HELICOPTER_ENTITY.get().create(level))
        val sunkenCar = checkNotNull(Eln2Vehicles.ARMORED_CAR_ENTITY.get().create(level))

        helicopter.moveTo(corner.x + 6.0, corner.y, corner.z + 7.0, 0.0f, 0.0f)
        level.addFreshEntity(helicopter)
        sunkenCar.moveTo(corner.x + 12.0, corner.y - 2.0, corner.z + 18.0, 40.0f, 0.0f)
        level.addFreshEntity(sunkenCar)

        return@Scene {
            if (isDriving && player.vehicle == null) {
                player.setGameMode(GameType.CREATIVE)
                player.startRiding(helicopter, true)
            }

            if (!isDriving && player.vehicle != null) {
                player.stopRiding()
                player.setGameMode(GameType.SPECTATOR)
                level.setWeatherParameters(6000, 0, false, false)
            }

            if (isDriving && isRaining && !level.isRaining) {
                level.setWeatherParameters(0, 6000, true, false)
            }
        }
    }

    private fun turnHead(minecraft: Minecraft, angle: Float) {
        val player = checkNotNull(minecraft.player)
        val vehicle = checkNotNull(player.vehicle)

        player.yRot = vehicle.yRot + angle
        player.yRotO = player.yRot
        player.xRot = 5.0f
        player.xRotO = player.xRot
    }

    private fun checkRide(minecraft: Minecraft, isExpected: (MotorbikeEntity) -> Boolean) {
        val motorbike = checkNotNull(minecraft.player?.vehicle as? MotorbikeEntity) {
            "The player is not on the motorbike"
        }

        println("Ride: ${motorbike.speed} m/s, ${motorbike.poseAt(1.0f)}, steering ${motorbike.steeringAngle}")

        check(isExpected(motorbike)) {
            "The motorbike does not ride as expected"
        }
    }

    private val MOTORBIKE = Scene(
        "motorbike",
        listOf(
            Shot("left", Vec3(6.6, 1.5, 7.0), Vec3(4.0, 0.6, 5.0), 60),
            Shot("right", Vec3(1.4, 1.3, 6.8), Vec3(4.0, 0.6, 5.0), 10),
            Shot("flat_tires", Vec3(10.8, 1.2, 3.4), Vec3(8.5, 0.5, 5.0), 10),
            Shot("mounted", Vec3(4.0, 2.0, 0.0), Vec3(4.0, 1.6, 20.0), 30) { sit(it, CameraType.THIRD_PERSON_BACK) },
            Shot("mounted_side", Vec3(4.0, 2.0, 0.0), Vec3(4.0, 1.6, 20.0), 6) { turnHead(it, 90.0f) },
            Shot("riding", Vec3(4.0, 2.0, 0.0), Vec3(4.0, 1.6, 20.0), 50) {
                turnHead(it, 0.0f)
                hold(it, it.options.keyUp)
            },
            Shot("curve", Vec3(4.0, 2.0, 0.0), Vec3(4.0, 1.6, 20.0), 14) { minecraft ->
                checkRide(minecraft) { it.speed > 8.0 && abs(it.poseAt(1.0f).roll) < 0.1 }
                hold(minecraft, minecraft.options.keyUp, minecraft.options.keyLeft)
            },
            Shot("curve_front", Vec3(4.0, 2.0, 0.0), Vec3(4.0, 1.6, 20.0), 6) { minecraft ->
                checkRide(minecraft) { it.poseAt(1.0f).roll < -0.2 }
                sit(minecraft, CameraType.THIRD_PERSON_FRONT)
            },
            Shot("cockpit_curve", Vec3(4.0, 2.0, 0.0), Vec3(4.0, 1.6, 20.0), 6) { sit(it, CameraType.FIRST_PERSON) },
            Shot("cockpit", Vec3(4.0, 2.0, 0.0), Vec3(4.0, 1.6, 20.0), 24) { hold(it, it.options.keyUp) },
            Shot("parked", Vec3(-4.0, 3.0, 0.0), Vec3(8.5, 0.6, 5.0), 20) {
                hold(it)
                getOut(it)
            }
        )
    ) {
        isDriving = false

        for (x in -10..60) {
            for (z in -4..90) {
                level.setBlockAndUpdate(position(x, -1, z), Blocks.GRASS_BLOCK.defaultBlockState())
            }
        }

        val corner = Vec3.atLowerCornerOf(position(0, 0, 0))

        fun placeMotorbike(x: Double): MotorbikeEntity {
            val motorbike = checkNotNull(Eln2Vehicles.MOTORBIKE_ENTITY.get().create(level))

            motorbike.moveTo(corner.x + x, corner.y, corner.z + 5.0, 0.0f, 0.0f)
            motorbike.tank.fill(FluidStack(Eln2ForgeFluids.NAPHTHA.get(), 150), IFluidHandler.FluidAction.EXECUTE)
            level.addFreshEntity(motorbike)

            return motorbike
        }

        val ridden = placeMotorbike(4.0)
        val damaged = placeMotorbike(8.5)

        MotorbikeEntity.WHEELS.forEach { damaged.damagePart(it, 1000.0) }

        return@Scene {
            if (isDriving && player.vehicle == null) {
                player.setGameMode(GameType.CREATIVE)
                player.startRiding(ridden, true)
                ridden.setIgnition(true)
                ridden.setHeadlights(true)
            }

            if (!isDriving && player.vehicle != null) {
                player.stopRiding()
                player.setGameMode(GameType.SPECTATOR)
            }
        }
    }

    private const val FOREST_START = 45

    private fun roughGround(z: Int) = if (z < 10) {
        0
    }
    else {
        floor(2.7 + 1.5 * sin(0.5 * z) + 1.2 * sin(0.17 * z + 1.0)).toInt()
    }

    private fun SceneBuilder.plantOak(x: Int, y: Int, z: Int) {
        val leaves = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true)

        for ((layer, radius) in listOf(2, 2, 1, 1).withIndex()) {
            for (offsetX in -radius..radius) {
                for (offsetZ in -radius..radius) {
                    level.setBlockAndUpdate(position(x + offsetX, y + 2 + layer, z + offsetZ), leaves)
                }
            }
        }

        for (height in 0..4) {
            level.setBlockAndUpdate(position(x, y + height, z), Blocks.OAK_LOG.defaultBlockState())
        }
    }

    private fun checkCalmView(name: String, maximumSwayRate: Double) {
        val motion = ChaseViewRecorder.finish(name)

        check(motion.way > 25.0) {
            "The motorbike only rode ${motion.way} m over the $name"
        }

        check(motion.tiltRate < 30.0 && motion.liftRate < 3.0 && motion.swayRate < maximumSwayRate) {
            "The camera whips around over the $name"
        }
    }

    private val ROUGH_RIDE = Scene(
        "rough_ride",
        listOf(
            Shot("hills", Vec3(6.0, 3.0, 0.0), Vec3(6.0, 1.6, 20.0), 130) {
                sit(it, CameraType.THIRD_PERSON_BACK)
                hold(it, it.options.keyUp)
                ChaseViewRecorder.start()
            },
            Shot("forest", Vec3(6.0, 3.0, 0.0), Vec3(6.0, 1.6, 20.0), 130) {
                checkCalmView("hills", 1.5)
                ChaseViewRecorder.start()
            },
            Shot("parked", Vec3(-4.0, 6.0, 0.0), Vec3(6.0, 1.6, 20.0), 20) {
                checkCalmView("forest", 6.0)
                hold(it)
                getOut(it)
            }
        )
    ) {
        isDriving = false

        for (x in 0..12) {
            for (z in -4..170) {
                val ground = roughGround(z)

                for (y in -1 until ground) {
                    level.setBlockAndUpdate(position(x, y, z), Blocks.GRASS_BLOCK.defaultBlockState())
                }
            }
        }

        for (z in FOREST_START..160 step 7) {
            plantOak(4, roughGround(z), z)
            plantOak(9, roughGround(z + 3), z + 3)
        }

        val corner = Vec3.atLowerCornerOf(position(0, 0, 0))
        val motorbike = checkNotNull(Eln2Vehicles.MOTORBIKE_ENTITY.get().create(level))

        motorbike.moveTo(corner.x + 6.5, corner.y, corner.z + 2.0, 0.0f, 0.0f)
        motorbike.tank.fill(FluidStack(Eln2ForgeFluids.NAPHTHA.get(), 150), IFluidHandler.FluidAction.EXECUTE)
        level.addFreshEntity(motorbike)

        return@Scene {
            if (isDriving && player.vehicle == null) {
                player.setGameMode(GameType.CREATIVE)
                player.startRiding(motorbike, true)
                motorbike.setIgnition(true)
            }

            if (!isDriving && player.vehicle != null) {
                player.stopRiding()
                player.setGameMode(GameType.SPECTATOR)
            }
        }
    }

    private val CAR_POWER = Scene(
        "car_power",
        listOf(
            Shot("buggy", Vec3(7.4, 2.0, 0.6), Vec3(4.2, 0.5, 4.4), 60),
            Shot("buggy_clamps", Vec3(5.4, 1.4, 3.4), Vec3(4.0, 0.7, 5.6), 10),
            Shot("pedestal", Vec3(5.6, 1.4, 1.2), Vec3(4.5, 0.6, 3.2), 10),
            Shot("armored_car", Vec3(14.6, 2.6, 13.4), Vec3(11.0, 0.8, 9.0), 10),
            Shot("armored_clamps", Vec3(12.6, 2.4, 10.6), Vec3(11.0, 1.4, 8.4), 10),
            Shot("unused", Vec3(18.4, 1.6, 6.4), Vec3(17.4, 0.5, 4.4), 10)
        )
    ) {
        floor(21, 40)

        val buggy = place(checkNotNull(Eln2Vehicles.BUGGY_ENTITY.get().create(level)), 4.0, 7.0, true)
        val armoredCar = place(checkNotNull(Eln2Vehicles.ARMORED_CAR_ENTITY.get().create(level)), 11.0, 7.0, true)

        fun placePedestal(x: Int, z: Int): BlockPos {
            val pedestal = position(x, 0, z)
            val block = Eln2Vehicles.JUMPER_PEDESTAL_BLOCK.block.get()

            MachinePorts.placeCellBlock(level, pedestal, block.defaultBlockState())

            return pedestal
        }

        buggy.connectJumperCables(placePedestal(4, 3))
        armoredCar.connectJumperCables(placePedestal(12, 11))
        placePedestal(17, 4)

        return@Scene { }
    }

    private var stationPosition = BlockPos.ZERO

    private fun openStation(minecraft: Minecraft) = ShowcaseScenes.useBlock(minecraft, stationPosition)

    private val FLUID_TRANSPORT = Scene(
        "fluid_transport",
        listOf(
            Shot("overview", Vec3(11.5, 4.6, 14.5), Vec3(7.0, 0.8, 5.0), 60),
            Shot("warehouse", Vec3(5.6, 2.2, 6.6), Vec3(2.4, 0.9, 2.0), 10),
            Shot("stations", Vec3(9.6, 2.4, 7.4), Vec3(8.4, 0.9, 3.6), 10),
            Shot("station_side", Vec3(6.2, 1.7, 5.4), Vec3(7.5, 1.0, 3.5), 10),
            Shot("interface", Vec3(17.4, 2.0, 2.4), Vec3(15.4, 0.6, 5.0), 10),
            Shot("interface_station", Vec3(12.2, 2.6, 5.6), Vec3(15.0, 0.7, 3.4), 10),
            Shot("menu", Vec3(9.6, 2.4, 7.4), Vec3(8.4, 0.9, 3.6), 20, ::openStation)
        )
    ) {
        floor(22, 40)
        player.closeContainer()

        val diesel = Eln2ForgeFluids.DIESEL.get()
        val methane = Eln2ForgeFluids.METHANE.source.get()
        val barrel = Eln2ForgeFluids.STEEL_BARREL_BLOCK
        val steelCylinder = Eln2ForgeFluids.STEEL_GAS_CYLINDER_BLOCK
        val aluminiumCylinder = Eln2ForgeFluids.ALUMINIUM_GAS_CYLINDER_BLOCK

        fun fill(item: Item, fluid: Fluid, amount: Int) =
            (item as FluidContainerItem).createFilled(FluidStack(fluid, amount))

        fun container(
            x: Int, y: Int, z: Int,
            registryItem: BlockRegistry.BlockRegistryItem<FluidContainerBlock>,
            fluid: Fluid?,
            axis: Direction.Axis = Direction.Axis.Y
        ) {
            val state = registryItem.block.get().defaultBlockState().setValue(RotatedPillarBlock.AXIS, axis)

            level.setBlockAndUpdate(position(x, y, z), state)

            if (fluid != null) {
                (level.getBlockEntity(position(x, y, z)) as FluidContainerBlockEntity).content = FluidStack(fluid, 400)
            }
        }

        val liquids = listOf(
            diesel, Eln2ForgeFluids.METHANOL.source.get(), Eln2ForgeFluids.NAPHTHA.get(), Fluids.WATER,
            Eln2ForgeFluids.CONCENTRATED_SULFURIC_ACID.source.get(), null
        )

        for (x in 0..3) {
            for (y in 0..1) {
                container(x, y, 0, barrel, liquids[(x + y * 2) % liquids.size])
            }
        }

        for (x in 0..2) {
            container(x, 0, 1, barrel, liquids[(x + 3) % liquids.size], Direction.Axis.Z)
        }

        container(0, 1, 1, barrel, diesel, Direction.Axis.Z)
        container(3, 0, 2, steelCylinder, methane)
        container(4, 0, 2, aluminiumCylinder, Eln2ForgeFluids.HYDROGEN.source.get())
        container(4, 0, 1, steelCylinder, null)
        container(4, 0, 3, steelCylinder, Eln2ForgeFluids.OXYGEN.source.get(), Direction.Axis.X)

        fun station(x: Int, z: Int, machine: Eln2Processing.ProcessingMachineRegistryItem, content: ItemStack) {
            val block = machine.blockAndItem.block.get()
            val state = block.defaultBlockState()

            MachinePorts.placeCellBlock(level, position(x, 0, z), state)

            (level.getBlockEntity(position(x, 0, z)) as FillingStationBlockEntity<*>).also {
                it.inventory.setStackInSlot(0, content)
                it.tank.fillFractional(FractionalFluidStack(diesel, 640.0), IFluidHandler.FluidAction.EXECUTE)
            }
        }

        val tank = Eln2ForgeFluids.IRON_TANK.blockAndItem.block.get().defaultBlockState()

        MachinePorts.placeCellBlock(level, position(7, 0, 2), tank)
        level.setBlockAndUpdate(position(7, 0, 4), Blocks.BARREL.defaultBlockState())
        station(7, 3, Eln2Processing.FILLING_STATION_STEEL_KINETIC, fill(barrel.item.get(), diesel, 5200))
        station(
            9, 3, Eln2Processing.FILLING_STATION_INDUSTRIAL_DC_MOTOR,
            fill(steelCylinder.item.get(), methane, 14_000)
        )
        station(11, 3, Eln2Processing.FILLING_STATION_BRUSHED_DC_MOTOR, ItemStack.EMPTY)
        stationPosition = position(7, 0, 3)

        place(checkNotNull(Eln2Vehicles.BUGGY_ENTITY.get().create(level)), 16.0, 7.0, false)

        MachinePorts.placeCellBlock(level, position(15, 0, 2), tank)
        station(15, 3, Eln2Processing.FILLING_STATION_PRIMITIVE_KINETIC, ItemStack(barrel.item.get()))
        level.setBlockAndUpdate(
            position(15, 0, 4), Eln2Vehicles.VEHICLE_INTERFACE_BLOCK.block.get().defaultBlockState()
        )

        return@Scene null
    }

    val ALL = listOf(
        VEHICLES, HEADLIGHTS, BULLET_HOLES, ADDED_PLATES, BURNING_METAL, HELICOPTER, FLIGHT, GLASS_AND_WATER,
        MOTORBIKE, ROUGH_RIDE, CAR_POWER, FLUID_TRANSPORT
    )
}
