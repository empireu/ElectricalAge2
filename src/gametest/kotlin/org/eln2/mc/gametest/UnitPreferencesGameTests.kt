package org.eln2.mc.gametest

import io.netty.buffer.Unpooled
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.CELSIUS
import org.ageseries.libage.data.FAHRENHEIT
import org.ageseries.libage.data.OptionalDouble
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.REVOLUTION_PER_MINUTE
import org.ageseries.libage.data.REVOLUTION_PER_SECOND
import org.eln2.mc.MODID
import org.eln2.mc.common.ScrewdriverUnit
import org.eln2.mc.common.UnitPreferences
import org.eln2.mc.common.content.FuelBurnerBlockEntity
import org.eln2.mc.common.content.ScrewdriverInteractable
import org.eln2.mc.common.content.ScrewdriverItem
import org.eln2.mc.common.content.VariableSpeedMotorCell
import org.eln2.mc.common.content.modules.Eln2HeatGenerators
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Tools

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object UnitPreferencesGameTests {
    private const val TOLERANCE = 1e-6

    @GameTest(template = ARENA)
    @JvmStatic
    fun typedValuesUseTheUnitsOfThePlayer(helper: GameTestHelper) {
        val position = arenaPosition(8, 8)
        val burner = helper.placeCellBlock(
            position, Eln2HeatGenerators.FUEL_BURNER_BLOCK.block.get()
        ) as FuelBurnerBlockEntity
        val motor = helper.placePart(4, 8, Eln2Kinetic.VARIABLE_SPEED_MOTOR_PART)
        val motorCell = motor.cellAs<VariableSpeedMotorCell>()
        val player = helper.placeServerPlayer(arenaPosition(8, 11))
        val screwdriver = Eln2Tools.SCREWDRIVER.get() as ScrewdriverItem
        val hit = BlockHitResult(Vec3.atCenterOf(burner.blockPos), Direction.UP, burner.blockPos, false)
        val context = UseOnContext(player, InteractionHand.MAIN_HAND, hit)

        fun type(target: ScrewdriverInteractable, value: Double) {
            target.applyScrewdriver(screwdriver, context, OptionalDouble.wrap(value))
        }

        type(burner, 700.0)
        type(motor as ScrewdriverInteractable, 30.0)
        checkClose(700.0, !burner.cell.setpoint, TOLERANCE, "Setpoint typed without a preference")
        checkClose(30.0, !motorCell.setpoint, TOLERANCE, "Speed typed without a preference")

        val message = UnitPreferences.Message(mapOf("Temperature" to "C", "AngularVelocity" to "rpm", "Nothing" to "x"))
        val buffer = FriendlyByteBuf(Unpooled.buffer())

        UnitPreferences.Message.encode(message, buffer)
        UnitPreferences.setPlayer(player.uuid, UnitPreferences.Message.decode(buffer).overrides)

        type(burner, 600.0)
        type(motor, 500.0)
        checkClose(!Quantity(600.0, CELSIUS), !burner.cell.setpoint, TOLERANCE, "Setpoint typed in Celsius")
        checkClose(!Quantity(500.0, REVOLUTION_PER_MINUTE), !motorCell.setpoint, TOLERANCE, "Speed typed in rpm")

        val knobSpeed = ScrewdriverUnit.of(REVOLUTION_PER_SECOND).interpret(player, 600.0)

        checkClose(10.0, knobSpeed, 1e-4, "Speed of a knob in rev/s, typed in rpm")

        UnitPreferences.setPlayer(player.uuid, mapOf("Temperature" to "F"))

        val fahrenheit = UnitPreferences.classify(player, Quantity(212.0, FAHRENHEIT))
        val knobTemperature = ScrewdriverUnit.of(CELSIUS).interpret(player, 212.0)

        checkClose(100.0, knobTemperature, 1e-4, "Temperature of a knob in Celsius, typed in Fahrenheit")

        checkThat(fahrenheit.startsWith("212") && fahrenheit.endsWith("F")) {
            "The answer in Fahrenheit is $fahrenheit"
        }

        player.leave()
        type(burner, 650.0)
        checkClose(650.0, !burner.cell.setpoint, TOLERANCE, "Setpoint after the player left")
        helper.succeed()
    }
}
