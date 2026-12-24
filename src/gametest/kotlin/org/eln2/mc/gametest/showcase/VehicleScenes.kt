package org.eln2.mc.gametest.showcase

import net.minecraft.client.CameraType
import net.minecraft.client.Minecraft
import net.minecraft.world.entity.EntityType
import net.minecraft.world.level.GameType
import net.minecraft.world.level.Level
import net.minecraft.world.phys.Vec3
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import org.eln2.mc.client.vehicles.DashboardScreen
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Vehicles
import org.eln2.mc.common.content.vehicles.CarEntity
import org.eln2.mc.common.content.vehicles.CarOptions
import org.eln2.mc.common.content.vehicles.VehicleControls
import org.eln2.mc.common.content.vehicles.VehicleEntity
import org.eln2.mc.common.content.vehicles.VehiclePartOptions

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

    val ALL = listOf(VEHICLES)
}
