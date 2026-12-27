package org.eln2.mc.common.content.processing

import net.minecraft.ChatFormatting
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.MenuType
import net.minecraft.world.inventory.SimpleContainerData
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.items.SlotItemHandler
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.map
import org.eln2.mc.MODID
import org.eln2.mc.common.containers.ContainerHelper
import org.eln2.mc.common.containers.MyAbstractContainerScreen

class ReactionMenuData : SimpleContainerData(TANK_DATA + 2 * TANK_COUNT) {
    var temperature: Quantity<Temperature>
        get() = Quantity(this.get(TEMPERATURE).toDouble(), KELVIN)
        set(value) { this.set(TEMPERATURE, (!value).toInt()) }

    var minTemperature: Quantity<Temperature>
        get() = Quantity(this.get(MIN_TEMPERATURE).toDouble(), KELVIN)
        set(value) { this.set(MIN_TEMPERATURE, (!value).toInt()) }

    var maxTemperature: Quantity<Temperature>
        get() = Quantity(this.get(MAX_TEMPERATURE).toDouble(), KELVIN)
        set(value) { this.set(MAX_TEMPERATURE, (!value).toInt()) }

    var progress: Double
        get() = this.get(PROGRESS) / RESOLUTION
        set(value) { this.set(PROGRESS, (value * RESOLUTION).toInt()) }

    var drive: Double
        get() = this.get(DRIVE) / RESOLUTION
        set(value) { this.set(DRIVE, (value * RESOLUTION).toInt()) }

    var status: Int
        get() = this.get(STATUS)
        set(value) { this.set(STATUS, value) }

    fun setWindow(conditions: ReactionConditions?) {
        minTemperature = conditions?.minTemperature ?: Quantity(0.0)
        maxTemperature = conditions?.maxTemperature ?: Quantity(0.0)
    }

    fun getFluid(tank: Int) = FluidStack(
        BuiltInRegistries.FLUID.byId(this.get(TANK_DATA + 2 * tank)),
        this.get(TANK_DATA + 2 * tank + 1)
    )

    fun setFluid(tank: Int, fluid: FluidStack) {
        this.set(TANK_DATA + 2 * tank, BuiltInRegistries.FLUID.getId(fluid.fluid))
        this.set(TANK_DATA + 2 * tank + 1, fluid.amount)
    }

    companion object {
        const val TANK_COUNT = 2 * ReactingRecipe.MAX_FLUIDS

        private const val TEMPERATURE = 0
        private const val MIN_TEMPERATURE = 1
        private const val MAX_TEMPERATURE = 2
        private const val PROGRESS = 3
        private const val DRIVE = 4
        private const val STATUS = 5
        private const val TANK_DATA = 6
        private const val RESOLUTION = 16384.0
    }
}

abstract class ReactionMenu(
    type: MenuType<*>,
    pContainerId: Int,
    playerInventory: Inventory,
    inventory: ReactionInventory,
    val data: ReactionMenuData
) : AbstractContainerMenu(type, pContainerId) {
    init {
        addSlot(SlotItemHandler(inventory, ReactionInventory.INPUT, 62, 18))
        addSlot(SlotItemHandler(inventory, ReactionInventory.CATALYST, 62, 38))
        addSlot(SlotItemHandler(inventory, ReactionInventory.OUTPUT, 152, 28))
        addDataSlots(data)
        ContainerHelper.addPlayerGrid(playerInventory, this::addSlot)
    }

    override fun quickMoveStack(pPlayer: Player, pIndex: Int) = ContainerHelper.quickMove(slots, pPlayer, pIndex)
}

data class ReactionScreenOptions(
    val texture: ResourceLocation,
    val tankCapacity: Double,
    val maxTemperature: Double,
    val driveColor: Int
)

abstract class ReactionScreen<M : ReactionMenu>(
    menu: M,
    playerInventory: Inventory,
    title: Component,
    private val options: ReactionScreenOptions
) : MyAbstractContainerScreen<M>(menu, playerInventory, title) {
    protected abstract val status: Component
    protected abstract val driveDescription: Component

    override fun renderBg(pGuiGraphics: GuiGraphics, pPartialTick: Float, pMouseX: Int, pMouseY: Int) {
        blitHelper(pGuiGraphics, options.texture)
        renderTemperature(pGuiGraphics)

        if (options.tankCapacity > 0.0) {
            TANK_X.indices.forEach { renderTank(pGuiGraphics, it) }
        }

        pGuiGraphics.fill(
            leftPos + DRIVE_X, topPos + DRIVE_Y,
            leftPos + DRIVE_X + (menu.data.drive * DRIVE_WIDTH).toInt(), topPos + DRIVE_Y + DRIVE_HEIGHT,
            options.driveColor
        )

        pGuiGraphics.blit(
            options.texture,
            leftPos + ARROW_X, topPos + ARROW_Y,
            FILL_U, ARROW_V,
            (menu.data.progress * ARROW_WIDTH).toInt(), ARROW_HEIGHT
        )
    }

    private fun renderTank(graphics: GuiGraphics, tank: Int) {
        val fluid = menu.data.getFluid(tank)

        if (fluid.isEmpty) {
            return
        }

        val height = (fluid.amount * GAUGE_HEIGHT / options.tankCapacity).toInt().coerceIn(1, GAUGE_HEIGHT)
        val left = leftPos + TANK_X[tank]
        val bottom = topPos + GAUGE_Y + GAUGE_HEIGHT
        val color = IClientFluidTypeExtensions.of(fluid.fluid).tintColor or OPAQUE

        graphics.fill(left, bottom - height, left + TANK_WIDTH, bottom, color)
    }

    private fun temperatureHeight(temperature: Quantity<Temperature>) =
        map(!temperature, MIN_TEMPERATURE, options.maxTemperature, 0.0, GAUGE_HEIGHT.toDouble())
            .toInt()
            .coerceIn(0, GAUGE_HEIGHT)

    private fun renderTemperature(graphics: GuiGraphics) {
        val left = leftPos + THERMOMETER_X
        val bottom = topPos + GAUGE_Y + GAUGE_HEIGHT
        val height = temperatureHeight(menu.data.temperature)

        graphics.blit(options.texture, left, bottom - height, FILL_U, GAUGE_HEIGHT - height, THERMOMETER_WIDTH, height)

        if (!menu.data.maxTemperature > 0.0) {
            listOf(menu.data.minTemperature, menu.data.maxTemperature).forEach {
                val marker = bottom - temperatureHeight(it)

                graphics.fill(left - 1, marker, left + THERMOMETER_WIDTH + 1, marker + 1, MARKER_COLOR)
            }
        }
    }

    override fun renderLabels(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int) {
        super.renderLabels(pGuiGraphics, pMouseX, pMouseY)
        pGuiGraphics.drawString(font, status, STATUS_X, STATUS_Y, LABEL_COLOR, false)
    }

    override fun render(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int, pPartialTick: Float) {
        super.render(pGuiGraphics, pMouseX, pMouseY, pPartialTick)

        val text = describe(pMouseX.toDouble(), pMouseY.toDouble())

        if (text.isNotEmpty()) {
            pGuiGraphics.renderComponentTooltip(font, text, pMouseX, pMouseY)
        }
    }

    private fun describeTemperature(): List<Component> {
        val temperature = Component.literal(menu.data.temperature.classify())

        if (!menu.data.maxTemperature <= 0.0) {
            return listOf(temperature)
        }

        return listOf(
            temperature,
            Component.translatable(
                "tooltip.$MODID.reaction.window",
                menu.data.minTemperature.classify(),
                menu.data.maxTemperature.classify()
            ).withStyle(ChatFormatting.GRAY)
        )
    }

    private fun describe(mouseX: Double, mouseY: Double): List<Component> {
        if (isHovering(THERMOMETER_X, GAUGE_Y, THERMOMETER_WIDTH, GAUGE_HEIGHT, mouseX, mouseY)) {
            return describeTemperature()
        }

        if (isHovering(DRIVE_X, DRIVE_Y, DRIVE_WIDTH, DRIVE_HEIGHT, mouseX, mouseY)) {
            return listOf(driveDescription)
        }

        if (options.tankCapacity <= 0.0) {
            return emptyList()
        }

        val tank = TANK_X.indices.firstOrNull {
            isHovering(TANK_X[it], GAUGE_Y, TANK_WIDTH, GAUGE_HEIGHT, mouseX, mouseY)
        } ?: return emptyList()

        val fluid = menu.data.getFluid(tank)

        return if (fluid.isEmpty) {
            listOf(Component.translatable("tooltip.$MODID.reaction.empty"))
        }
        else {
            listOf(
                fluid.displayName,
                Component.literal("%d / %.0f mB".format(fluid.amount, options.tankCapacity)).withStyle(ChatFormatting.GRAY)
            )
        }
    }

    companion object {
        private val TANK_X = listOf(26, 43, 118, 135)
        private const val OPAQUE = 0xFF000000.toInt()
        private const val MIN_TEMPERATURE = 273.15
        private const val FILL_U = 176
        private const val GAUGE_Y = 17
        private const val GAUGE_HEIGHT = 40
        private const val TANK_WIDTH = 12
        private const val THERMOMETER_X = 10
        private const val THERMOMETER_WIDTH = 8
        private const val MARKER_COLOR = 0xFF202020.toInt()
        private const val DRIVE_X = 84
        private const val DRIVE_Y = 45
        private const val DRIVE_WIDTH = 28
        private const val DRIVE_HEIGHT = 3
        private const val ARROW_X = 84
        private const val ARROW_Y = 28
        private const val ARROW_V = 42
        private const val ARROW_WIDTH = 28
        private const val ARROW_HEIGHT = 12
        private const val STATUS_X = 10
        private const val STATUS_Y = 64
        private const val LABEL_COLOR = 0x404040
    }
}
