@file:Suppress("unused")

package org.eln2.mc.common.content.modules

import dev.engine_room.flywheel.lib.model.baked.PartialModel
import net.minecraft.client.gui.screens.MenuScreens
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.geometry.Vector3d
import org.ageseries.libage.mathematics.geometry.Vector4d
import org.ageseries.libage.sim.ChemicalElement
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.ThermalMassDefinition
import org.ageseries.libage.sim.electrical.ElectricalSimulation
import org.eln2.mc.FrictionNodeDescription
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.BasicPartVisual
import org.eln2.mc.client.render.foundation.ConnectedPartVisual
import org.eln2.mc.client.render.foundation.FlwVisualizerRegistry.setPartVisualizer
import org.eln2.mc.client.render.foundation.MyColor
import org.eln2.mc.common.ScrewdriverUnit
import org.eln2.mc.common.cells.CellRegistry.cellImmediate
import org.eln2.mc.common.cells.CellRegistry.cellMemoize
import org.eln2.mc.common.cells.foundation.CellFactory
import org.eln2.mc.common.cells.foundation.ElectricalSize
import org.eln2.mc.common.containers.ContainerRegistry.menu
import org.eln2.mc.common.content.*
import org.eln2.mc.common.content.OscilloscopePart.OscilloscopeScreen
import org.eln2.mc.common.grids.GridMaterialCategory
import org.eln2.mc.common.items.blacklistCreativeTab
import org.eln2.mc.common.parts.PartRegistry.partImmediateBB
import org.eln2.mc.common.parts.PartRegistry.partMemoizeBB
import org.eln2.mc.common.parts.foundation.PartFactory
import org.eln2.mc.common.parts.foundation.eln2ReadPartGuiData
import org.eln2.mc.common.sounds.SoundRegistry.soundEventVariableRange
import org.eln2.mc.directionPoleMapPlanar
import org.eln2.mc.mathematics.Base6Direction3d
import org.eln2.mc.mathematics.Base6Direction3dMask
import org.eln2.mc.monopolarMapPlanar
import org.eln2.mc.nullMonopoleMap

object Eln2Signal : ContentModule() {
    override fun registerPartVisualizers() {
        setPartVisualizer<OscilloscopePart>(FLAT_OSCILLOSCOPE_PART.part.get()) { ctx, part ->
            BasicPartVisual(
                ctx, part,
                FlwModels.FLAT_OSCILLOSCOPE_PART
            )
        }

        setPartVisualizer<OscilloscopePart>(BASIC_SINGLE_CHANNEL_OSCILLOSCOPE_PART.part.get()) { ctx, part ->
            BasicPartVisual(
                ctx, part,
                FlwModels.BASIC_SINGLE_CHANNEL_OSCILLOSCOPE_PART,
                smoothLighting = true
            )
        }

        setPartVisualizer<AnalogOscilloscopePart>(ANALOG_OSCILLOSCOPE_PART.part.get()) { ctx, part ->
            ConnectedPartVisual(ctx, part, FlwModels.ANALOG_OSCILLOSCOPE_BODY, ANALOG_OSCILLOSCOPE_CONNECTIONS)
        }
    }

    override fun setupScreens() {
        MenuScreens.register(FLAT_OSCILLOSCOPE_MENU.get(), ::OscilloscopeScreen)
        MenuScreens.register(ANALOG_OSCILLOSCOPE_MENU.get(), ::AnalogOscilloscopeScreen)
    }

    //#region Probes

    // All probe models should be made like this, and all cells use these directions.
    val STANDARD_PROBE_PLUS_DIRECTION = Base6Direction3d.Front
    val STANDARD_PROBE_MINUS_DIRECTION = Base6Direction3d.Back
    val STANDARD_PROBE_OUTPUT_DIRECTION = Base6Direction3d.Right

    val STANDARD_PROBE_COMPARER_MAP = directionPoleMapPlanar(STANDARD_PROBE_PLUS_DIRECTION, STANDARD_PROBE_MINUS_DIRECTION)
    val STANDARD_PROBE_OUTPUT_MAP = monopolarMapPlanar(STANDARD_PROBE_OUTPUT_DIRECTION)

    val STANDARD_PROBE_MODELS = mapOf(
        STANDARD_PROBE_PLUS_DIRECTION to FlwModels.STANDARD_CONNECTION,
        STANDARD_PROBE_MINUS_DIRECTION to FlwModels.STANDARD_CONNECTION,
        STANDARD_PROBE_OUTPUT_DIRECTION to FlwModels.SIGNAL_WIRE_CONNECTION.hub
    )

    val POTENTIAL_PROBE_CELL = cellImmediate("potential_probe") {
        ElectricalProbeCell(
            it,
            STANDARD_PROBE_COMPARER_MAP,
            ElectricalSize.Standard,
            STANDARD_PROBE_OUTPUT_MAP,
            ElectricalProbeType.Potential
        )
    }

    val POTENTIAL_PROBE_PART = partImmediateBB("potential_probe", 6.0, 2.025, 9.5) {
        ElectricalProbePart(
            it,
            FlwModels.POTENTIAL_PROBE_BODY,
            STANDARD_PROBE_MODELS,
            POTENTIAL_PROBE_CELL.get()
        )
    }

    val CURRENT_PROBE_CELL = cellImmediate("current_probe") {
        ElectricalProbeCell(
            it,
            STANDARD_PROBE_COMPARER_MAP,
            ElectricalSize.Standard,
            STANDARD_PROBE_OUTPUT_MAP,
            ElectricalProbeType.Current
        )
    }

    val CURRENT_PROBE_PART = partImmediateBB("current_probe", 6.0, 2.025, 9.5) {
        ElectricalProbePart(
            it,
            FlwModels.CURRENT_PROBE_BODY,
            STANDARD_PROBE_MODELS,
            CURRENT_PROBE_CELL.get()
        )
    }

    //#endregion

    //#region Relays

    val RELAY_CELL = cellMemoize("relay") {
        val options = RelayOptions(
            Quantity(1e-5, OHM),
            Quantity(ElectricalSimulation.MAX_RESISTANCE, OHM),
            ThermalMassDefinition(
                ChemicalElement.Iron.asMaterial,
                mass = Quantity(0.5, KILOGRAM)
            ),
            Quantity(200.0, CELSIUS),
            Quantity(1000.0, VOLT),
            maxSwitchingInterval = 40
        )

        val leakage = ConnectionParameters.DEFAULT

        CellFactory {
            RelayCell(it, STANDARD_PROBE_COMPARER_MAP, ElectricalSize.Standard, STANDARD_PROBE_OUTPUT_MAP, options, leakage)
        }
    }

    val RELAY_PART = partImmediateBB("relay", 6.0, 2.025, 9.5) {
        RelayPart(
            it,
            FlwModels.RELAY_BODY,
            FlwModels.RELAY_CONTACT,
            Vector3d(0.0, -1.0 / 16.0, 0.0),
            STANDARD_PROBE_MODELS,
            RELAY_CELL.get()
        )
    }

    //#endregion

    //#region Signal OpAmp

    val SIGNAL_OPAMP_INPUT_A_MAP = monopolarMapPlanar(Base6Direction3d.Left)
    val SIGNAL_OPAMP_INPUT_B_MAP = monopolarMapPlanar(Base6Direction3d.Right)
    val SIGNAL_OPAMP_OUTPUT_MAP = monopolarMapPlanar(Base6Direction3d.Front)

    val SIGNAL_OPAMP_MODELS = mapOf(
        Base6Direction3d.Left to FlwModels.SIGNAL_WIRE_CONNECTION.hub,
        Base6Direction3d.Right to FlwModels.SIGNAL_WIRE_CONNECTION.hub,
        Base6Direction3d.Front to FlwModels.SIGNAL_WIRE_CONNECTION.hub
    )

    val SIGNAL_OPAMP_CELL = cellImmediate("signal_opamp") {
        SignalOpAmpCell(it, SIGNAL_OPAMP_INPUT_A_MAP, SIGNAL_OPAMP_INPUT_B_MAP, SIGNAL_OPAMP_OUTPUT_MAP)
    }

    val SIGNAL_OPAMP_PART = partImmediateBB("signal_opamp", 7.2, 3.2, 7.2) {
        SignalOpAmpPart(it, SIGNAL_OPAMP_CELL.get())
    }

    //#region

    //#region Signal Reference

    val SIGNAL_REFERENCE_MODELS = mapOf(
        Base6Direction3d.Left to FlwModels.SIGNAL_WIRE_CONNECTION.hub,
        Base6Direction3d.Right to FlwModels.SIGNAL_WIRE_CONNECTION.hub,
        Base6Direction3d.Front to FlwModels.SIGNAL_WIRE_CONNECTION.hub,
        Base6Direction3d.Back to FlwModels.SIGNAL_WIRE_CONNECTION.hub
    )

    val SIGNAL_REFERENCE_OUTPUT_MAP = monopolarMapPlanar(Base6Direction3dMask.HORIZONTALS)

    val SIGNAL_REFERENCE_CELL = cellImmediate("signal_reference") {
        SignalReferenceCell(it, SIGNAL_REFERENCE_OUTPUT_MAP)
    }

    val SIGNAL_REFERENCE_PART = partImmediateBB("signal_reference", 7.2, 2.8, 7.2) {
        SignalReferencePart(it, SIGNAL_REFERENCE_CELL.get())
    }

    //#endregion

    //#region Signal Capacitor

    val SIGNAL_CAPACITOR_MODELS = mapOf(
        Base6Direction3d.Left to FlwModels.SIGNAL_WIRE_CONNECTION.hub,
        Base6Direction3d.Right to FlwModels.SIGNAL_WIRE_CONNECTION.hub,
        Base6Direction3d.Front to FlwModels.SIGNAL_WIRE_CONNECTION.hub,
        Base6Direction3d.Back to FlwModels.SIGNAL_WIRE_CONNECTION.hub
    )

    val SIGNAL_CAPACITOR_SIGNAL_MAP = monopolarMapPlanar(Base6Direction3dMask.HORIZONTALS)

    val SIGNAL_CAPACITOR_CELL = cellImmediate("signal_capacitor") {
        SignalCapacitorCell(it, SIGNAL_CAPACITOR_SIGNAL_MAP)
    }

    val SIGNAL_CAPACITOR_PART = partImmediateBB("signal_capacitor", 7.2, 4.85, 7.2) {
        SignalCapacitorPart(it, SIGNAL_CAPACITOR_CELL.get())
    }

    //#endregion

    //#region Signal Relay

    val SIGNAL_RELAY_MODELS = mapOf(
        Base6Direction3d.Left to FlwModels.SIGNAL_WIRE_CONNECTION.hub,
        Base6Direction3d.Right to FlwModels.SIGNAL_WIRE_CONNECTION.hub,
        Base6Direction3d.Front to FlwModels.SIGNAL_WIRE_CONNECTION.hub,
        Base6Direction3d.Back to FlwModels.SIGNAL_WIRE_CONNECTION.hub
    )

    val SIGNAL_RELAY_CELL = cellMemoize("signal_relay") {
        val maps = SignalRelayMaps(
            restInput = monopolarMapPlanar(Base6Direction3d.Left),
            activeInput = monopolarMapPlanar(Base6Direction3d.Right),
            control = monopolarMapPlanar(Base6Direction3d.Back),
            output = monopolarMapPlanar(Base6Direction3d.Front)
        )

        CellFactory {
            SignalRelayCell(it, maps)
        }
    }

    val SIGNAL_RELAY_PART = partImmediateBB("signal_relay", 7.2, 2.9, 7.2) {
        SignalRelayPart(it, SIGNAL_RELAY_CELL.get())
    }

    //#endregion

    //#region Signal Clamper

    val SIGNAL_CLAMPER_INPUT_MAP = monopolarMapPlanar(Base6Direction3d.Front)
    val SIGNAL_CLAMPER_OUTPUT_MAP = monopolarMapPlanar(Base6Direction3d.Back)

    val SIGNAL_CLAMPER_MODELS = mapOf(
        Base6Direction3d.Front to FlwModels.SIGNAL_WIRE_CONNECTION.hub,
        Base6Direction3d.Back to FlwModels.SIGNAL_WIRE_CONNECTION.hub
    )

    val SIGNAL_CLAMPER_CELL = cellImmediate("signal_clamper") {
        SignalClamperCell(it, SIGNAL_CLAMPER_INPUT_MAP, SIGNAL_CLAMPER_OUTPUT_MAP)
    }

    val SIGNAL_CLAMPER_PART = partImmediateBB("signal_clamper", 7.2, 2.8, 7.2) {
        SignalClamperPart(it, SIGNAL_CLAMPER_CELL.get())
    }

    //#endregion

    //#region Signal PID

    val SIGNAL_PID_INPUT_MAP = monopolarMapPlanar(Base6Direction3d.Left)
    val SIGNAL_PID_REFERENCE_MAP = monopolarMapPlanar(Base6Direction3d.Right)
    val SIGNAL_PID_OUTPUT_MAP = monopolarMapPlanar(Base6Direction3d.Front)

    val SIGNAL_PID_MODELS = mapOf(
        Base6Direction3d.Left to FlwModels.SIGNAL_WIRE_CONNECTION.hub,
        Base6Direction3d.Right to FlwModels.SIGNAL_WIRE_CONNECTION.hub,
        Base6Direction3d.Front to FlwModels.SIGNAL_WIRE_CONNECTION.hub
    )

    val SIGNAL_PID_CELL = cellImmediate("signal_pid") {
        SignalPidCell(
            it,
            SIGNAL_PID_INPUT_MAP,
            SIGNAL_PID_REFERENCE_MAP,
            SIGNAL_PID_OUTPUT_MAP
        )
    }

    val SIGNAL_PID_PART = partImmediateBB("signal_pid", 7.2, 3.2, 7.2) {
        SignalPidPart(it, SIGNAL_PID_CELL.get())
    }

    //#endregion

    //#region Oscilloscopes

    val OSCILLOSCOPE_FIRST_COLOR = MyColor(255, 226, 176, 48)
    val OSCILLOSCOPE_SECOND_COLOR = MyColor(255, 64, 128, 196)

    val ANALOG_OSCILLOSCOPE_CONNECTIONS = mapOf(
        Base6Direction3d.Left to FlwModels.SIGNAL_WIRE_CONNECTION.hub,
        Base6Direction3d.Right to FlwModels.SIGNAL_WIRE_CONNECTION.hub
    )

    val ANALOG_OSCILLOSCOPE_CELL = cellMemoize("analog_oscilloscope") {
        val channelMaps = ANALOG_OSCILLOSCOPE_CONNECTIONS.keys.map { monopolarMapPlanar(it) }

        CellFactory {
            AnalogOscilloscopeCell(it, channelMaps)
        }
    }

    val ANALOG_OSCILLOSCOPE_PART = partImmediateBB("analog_oscilloscope", 13.6, 12.8, 14.0) {
        AnalogOscilloscopePart(it, ANALOG_OSCILLOSCOPE_CELL)
    }

    val ANALOG_OSCILLOSCOPE_MENU = menu("analog_oscilloscope") { id, inventory, buffer ->
        AnalogOscilloscopeMenu(id, buffer.eln2ReadPartGuiData<AnalogOscilloscopePart>(inventory))
    }

    val BASIC_TWO_CHANNEL_OSCILLOSCOPE_SPECIFICATION = OscilloscopeSpecification(
        2,
        10,
        1000,
        OscilloscopePalette.DEFAULT,
        0.02f,
        0.0075f,
        Vector4d(0.8, 0.8, 1.0, 0.2),
        11,
        0.5f
    )

    val BASIC_TWO_CHANNEL_OSCILLOSCOPE_CELL = cellImmediate("basic_two_channel_oscilloscope") {
        OscilloscopeCell(it, nullMonopoleMap(), BASIC_TWO_CHANNEL_OSCILLOSCOPE_SPECIFICATION)
    }

    val FLAT_OSCILLOSCOPE_MENU = menu("basic_two_channel_oscilloscope_menu") { i, inv, buf ->
        OscilloscopePart.OscilloscopeMenu(i, buf.eln2ReadPartGuiData<OscilloscopePart>(inv))
    }

    val FLAT_OSCILLOSCOPE_PART = partMemoizeBB("basic_two_channel_oscilloscope", 15.2, 0.75, 10.0) {
        val generators = OscilloscopeChannelGenerators.create {
            withGridTerminal {
                defineCellBoxTerminalBB(
                    0.375, 0.1, 6.0,
                    0.625, 0.5, 0.5,
                    highlightColor = specification.palette.colorsInt[0],
                    categories = listOf(GridMaterialCategory.SignalGrid)
                )
            }

            withGridTerminal {
                defineCellBoxTerminalBB(
                    0.375, 0.1, 9.475,
                    0.625, 0.5, 0.5,
                    highlightColor = specification.palette.colorsInt[1],
                    categories = listOf(GridMaterialCategory.SignalGrid)
                )
            }
        }

        PartFactory {
            OscilloscopePart(it, BASIC_TWO_CHANNEL_OSCILLOSCOPE_SPECIFICATION, generators, BASIC_TWO_CHANNEL_OSCILLOSCOPE_CELL.get())
        }
    }

    val BASIC_SINGLE_CHANNEL_OSCILLOSCOPE_SPECIFICATION = OscilloscopeSpecification(
        1,
        10,
        4096,
        OscilloscopePalette.DEFAULT,
        0.02f,
        0.0075f,
        Vector4d(0.8, 0.8, 1.0, 0.2),
        11,
        0.5f
    )

    val BASIC_SINGLE_CHANNEL_OSCILLOSCOPE_CELL = cellImmediate("basic_single_channel_oscilloscope") {
        OscilloscopeCell(it, monopolarMapPlanar(Base6Direction3d.Left), BASIC_SINGLE_CHANNEL_OSCILLOSCOPE_SPECIFICATION)
    }

    val BASIC_SINGLE_CHANNEL_OSCILLOSCOPE_PART = partMemoizeBB("basic_single_channel_oscilloscope", 15.2, 0.75, 10.0) {
        val generators = OscilloscopeChannelGenerators.create {
            withGridTerminal {
                defineCellBoxTerminalBB(
                    0.0, 0.0, 7.75,
                    1.0, 0.4, 0.5,
                    highlightColor = specification.palette.colorsInt[0],
                    categories = listOf(GridMaterialCategory.SignalGrid)
                )
            }
        }

        PartFactory {
            OscilloscopePart(it, BASIC_SINGLE_CHANNEL_OSCILLOSCOPE_SPECIFICATION, generators, BASIC_SINGLE_CHANNEL_OSCILLOSCOPE_CELL.get())
        }
    }.blacklistCreativeTab()

    //#endregion

    //#region Instruments

    private fun instrumentConnections(vararg directions: Base6Direction3d) =
        directions.associateWith { FlwModels.SIGNAL_WIRE_CONNECTION.hub }

    val PYROMETER_KNOBS = InstrumentKnobs(
        FlwModels.PYROMETER_KNOB_LOW,
        FlwModels.PYROMETER_KNOB_HIGH,
        lowX = 5.1,
        highX = 9.4,
        y = 4.0,
        z = 11.2,
        lowerLimit = -273.15,
        upperLimit = 3000.0,
        translationKey = "pyrometer",
        unit = ScrewdriverUnit.of(CELSIUS)
    )

    val PYROMETER_MODELS = InstrumentModels(
        FlwModels.PYROMETER_BODY,
        FlwModels.PYROMETER_NEEDLE,
        pivotX = 8.0,
        pivotZ = 8.6,
        instrumentConnections(Base6Direction3d.Back, Base6Direction3d.Left, Base6Direction3d.Right)
    )

    val PYROMETER_CELL = cellMemoize("pyrometer") {
        val signalMap = monopolarMapPlanar(Base6Direction3dMask.HORIZONTALS - Base6Direction3d.Front)
        val options = PyrometerOptions(reach = 4, InstrumentRange(0.0, 1000.0))

        CellFactory {
            PyrometerCell(it, signalMap, options)
        }
    }

    val PYROMETER_PART = partImmediateBB("pyrometer", 10.0, 5.0, 14.0) {
        PyrometerPart(it, PYROMETER_CELL)
    }

    val TACHOMETER_KNOBS = InstrumentKnobs(
        FlwModels.TACHOMETER_KNOB_LOW,
        FlwModels.TACHOMETER_KNOB_HIGH,
        lowX = 4.6,
        highX = 9.9,
        y = 12.5,
        z = 10.0,
        lowerLimit = 0.0,
        upperLimit = 200.0,
        translationKey = "tachometer",
        unit = ScrewdriverUnit.of(REVOLUTION_PER_SECOND)
    )

    val TACHOMETER_MODELS = InstrumentModels(
        FlwModels.TACHOMETER_BODY,
        FlwModels.TACHOMETER_NEEDLE,
        pivotX = 8.0,
        pivotZ = 7.0,
        instrumentConnections(Base6Direction3d.Left, Base6Direction3d.Right)
    )

    val TACHOMETER_CELL = cellMemoize("tachometer") {
        val signalMap = monopolarMapPlanar(Base6Direction3d.Left + Base6Direction3d.Right)

        val options = TachometerOptions(
            FrictionNodeDescription(
                Quantity(0.5, KILOGRAM_METER2),
                0.01,
                Quantity(0.1, NEWTON_METER),
                Quantity(0.2, NEWTON_METER)
            ),
            Eln2Kinetic.STEEL_JOINT_MAX_TORQUE,
            Quantity(100.0, REVOLUTION_PER_SECOND),
            InstrumentRange(0.0, 50.0)
        )

        CellFactory {
            TachometerCell(it, Eln2Kinetic.INLINE_SHAFT_MAP, signalMap, options)
        }
    }

    val TACHOMETER_PART = partImmediateBB("tachometer", 10.0, 13.5, 16.0) {
        TachometerPart(it, TACHOMETER_CELL, Eln2Kinetic.INLINE_SHAFT_MASK)
    }

    val REDSTONE_RECEIVER_SIDE = Base6Direction3d.Back

    val REDSTONE_RECEIVER_MODELS = InstrumentModels(
        FlwModels.REDSTONE_RECEIVER_BODY,
        FlwModels.REDSTONE_RECEIVER_NEEDLE,
        pivotX = 8.0,
        pivotZ = 8.0,
        instrumentConnections(Base6Direction3d.Front, Base6Direction3d.Left, Base6Direction3d.Right)
    )

    val REDSTONE_RECEIVER_CELL = cellMemoize("redstone_receiver") {
        val signalMap = monopolarMapPlanar(Base6Direction3dMask.HORIZONTALS - REDSTONE_RECEIVER_SIDE)

        CellFactory {
            RedstoneReceiverCell(it, signalMap)
        }
    }

    val REDSTONE_RECEIVER_PART = partImmediateBB("redstone_receiver", 10.0, 4.0, 16.0) {
        RedstoneReceiverPart(it, REDSTONE_RECEIVER_CELL)
    }

    val REDSTONE_EMITTER_SIDE = Base6Direction3d.Front

    val REDSTONE_EMITTER_MODELS = InstrumentModels(
        FlwModels.REDSTONE_EMITTER_BODY,
        FlwModels.REDSTONE_EMITTER_NEEDLE,
        pivotX = 8.0,
        pivotZ = 8.0,
        instrumentConnections(Base6Direction3d.Back, Base6Direction3d.Left, Base6Direction3d.Right)
    )

    val REDSTONE_EMITTER_CELL = cellMemoize("redstone_emitter") {
        val signalMap = monopolarMapPlanar(Base6Direction3dMask.HORIZONTALS - REDSTONE_EMITTER_SIDE)

        CellFactory {
            RedstoneEmitterCell(it, signalMap)
        }
    }

    val REDSTONE_EMITTER_PART = partImmediateBB("redstone_emitter", 10.0, 4.0, 16.0) {
        RedstoneEmitterPart(it, REDSTONE_EMITTER_CELL)
    }

    //#endregion

    //#region Telemetry

    val NIXIE_DISPLAY_KNOBS = InstrumentKnobs(
        FlwModels.NIXIE_DISPLAY_KNOB_LOW,
        FlwModels.NIXIE_DISPLAY_KNOB_HIGH,
        lowX = 2.2,
        highX = 12.3,
        y = 3.5,
        z = 10.0,
        lowerLimit = NixieFormat.MINIMUM,
        upperLimit = NixieFormat.MAXIMUM,
        translationKey = "nixie_display"
    )

    val NIXIE_DISPLAY_CONNECTIONS = instrumentConnections(
        Base6Direction3d.Front, Base6Direction3d.Back, Base6Direction3d.Left, Base6Direction3d.Right
    )

    val NIXIE_DISPLAY_CELL = cellMemoize("nixie_display") {
        val signalMap = monopolarMapPlanar(Base6Direction3dMask.HORIZONTALS)

        CellFactory {
            NixieDisplayCell(it, signalMap, InstrumentRange(0.0, 100.0))
        }
    }

    val NIXIE_DISPLAY_PART = partImmediateBB("nixie_display", 16.0, 3.5, 8.0) {
        NixieDisplayPart(it, NIXIE_DISPLAY_CELL)
    }

    val SIREN_CONNECTIONS = instrumentConnections(
        Base6Direction3d.Front, Base6Direction3d.Back, Base6Direction3d.Left, Base6Direction3d.Right
    )

    val SIREN_SOUND = soundEventVariableRange("siren.alarm")

    val SIREN_CELL = cellMemoize("siren") {
        val signalMap = monopolarMapPlanar(Base6Direction3dMask.HORIZONTALS)

        CellFactory {
            SirenCell(it, signalMap)
        }
    }

    val SIREN_PART = partImmediateBB("siren", 8.0, 8.0, 8.0) {
        SirenPart(it, SIREN_CELL)
    }

    val LEVEL_SENSOR_KNOBS = InstrumentKnobs(
        FlwModels.LEVEL_SENSOR_KNOB_LOW,
        FlwModels.LEVEL_SENSOR_KNOB_HIGH,
        lowX = 5.1,
        highX = 9.4,
        y = 3.5,
        z = 11.2,
        lowerLimit = 0.0,
        upperLimit = 100.0,
        translationKey = "level_sensor"
    )

    val LEVEL_SENSOR_MODELS = InstrumentModels(
        FlwModels.LEVEL_SENSOR_BODY,
        FlwModels.LEVEL_SENSOR_NEEDLE,
        pivotX = 8.0,
        pivotZ = 8.6,
        instrumentConnections(Base6Direction3d.Back, Base6Direction3d.Left, Base6Direction3d.Right)
    )

    val LEVEL_SENSOR_CELL = cellMemoize("level_sensor") {
        val signalMap = monopolarMapPlanar(Base6Direction3dMask.HORIZONTALS - Base6Direction3d.Front)

        CellFactory {
            LevelSensorCell(it, signalMap, InstrumentRange(0.0, 100.0))
        }
    }

    val LEVEL_SENSOR_PART = partImmediateBB("level_sensor", 10.0, 4.5, 14.0) {
        LevelSensorPart(it, LEVEL_SENSOR_CELL)
    }

    private fun radioModels(body: PartialModel, needle: PartialModel, knob: PartialModel) = RadioModels(
        InstrumentModels(
            body,
            needle,
            pivotX = 8.9,
            pivotZ = 7.4,
            instrumentConnections(
                Base6Direction3d.Front, Base6Direction3d.Back, Base6Direction3d.Left, Base6Direction3d.Right
            )
        ),
        knob
    )

    val RADIO_TRANSMITTER_MODELS = radioModels(
        FlwModels.RADIO_TRANSMITTER_BODY,
        FlwModels.RADIO_TRANSMITTER_NEEDLE,
        FlwModels.RADIO_TRANSMITTER_KNOB
    )

    val RADIO_TRANSMITTER_CELL = cellMemoize("radio_transmitter") {
        val signalMap = monopolarMapPlanar(Base6Direction3dMask.HORIZONTALS)

        CellFactory {
            RadioTransmitterCell(it, signalMap)
        }
    }

    val RADIO_TRANSMITTER_PART = partImmediateBB("radio_transmitter", 10.0, 4.0, 8.0) {
        RadioTransmitterPart(it, RADIO_TRANSMITTER_CELL)
    }

    val RADIO_RECEIVER_MODELS = radioModels(
        FlwModels.RADIO_RECEIVER_BODY,
        FlwModels.RADIO_RECEIVER_NEEDLE,
        FlwModels.RADIO_RECEIVER_KNOB
    )

    val RADIO_RECEIVER_CELL = cellMemoize("radio_receiver") {
        val signalMap = monopolarMapPlanar(Base6Direction3dMask.HORIZONTALS)

        CellFactory {
            RadioReceiverCell(it, signalMap)
        }
    }

    val RADIO_RECEIVER_PART = partImmediateBB("radio_receiver", 10.0, 4.0, 8.0) {
        RadioReceiverPart(it, RADIO_RECEIVER_CELL)
    }

    //#endregion
}
