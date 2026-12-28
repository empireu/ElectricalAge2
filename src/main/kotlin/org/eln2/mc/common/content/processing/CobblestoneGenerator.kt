package org.eln2.mc.common.content.processing

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.particles.BlockParticleOption
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import net.minecraft.sounds.SoundEvent
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.ContainerLevelAccess
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.items.ItemStackHandler
import net.minecraftforge.registries.RegistryObject
import org.ageseries.libage.data.Power
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.WATT
import org.eln2.mc.ClientOnly
import org.eln2.mc.MODID
import org.eln2.mc.ServerOnly
import org.eln2.mc.client.render.foundation.addScaledParticle
import org.eln2.mc.client.screens.ProgressSupplierMenu
import org.eln2.mc.common.containers.ContainerHelper
import org.eln2.mc.common.containers.ProgressContainerData
import org.eln2.mc.common.containers.SlotItemHandlerWithPlacePredicate
import org.eln2.mc.common.content.deliverItems
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.extensions.eln2StillValid

class CobblestoneGeneratorBlock<C : ProcessingCell>(workBox: ProcessingCellRegistryItem<C>) :
    ProcessingMachineBlock<C, CobblestoneGeneratorBlockEntity<C>>(workBox) {
    override fun getTitle(): MutableComponent = Component.translatable("menu.$MODID.cobblestone_generator")

    override fun createMenu(
        pBlockEntity: CobblestoneGeneratorBlockEntity<C>,
        pContainerId: Int,
        pPlayerInventory: Inventory
    ) = CobblestoneGeneratorMenu(pBlockEntity, pContainerId, pPlayerInventory)

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = CobblestoneGeneratorBlockEntity<C>(pPos, pState)

    override fun getLightEmission(state: BlockState, level: BlockGetter, pos: BlockPos) = LAVA_LIGHT

    companion object {
        private const val LAVA_LIGHT = 10
    }
}

/**
 * Drills cobblestone where its lava and water meet. It needs no ingredients, only work.
 * */
class CobblestoneGeneratorBlockEntity<C : ProcessingCell>(pPos: BlockPos, pState: BlockState) :
    ProcessingMachineBlockEntity<C>(pPos, pState) {
    override val sound: RegistryObject<SoundEvent>
        get() = Eln2Processing.COBBLESTONE_GENERATOR_SOUND

    @ServerOnly
    val data = ProgressContainerData()

    val inventory = object : ItemStackHandler(1) {
        override fun isItemValid(slot: Int, stack: ItemStack) = false

        override fun onContentsChanged(slot: Int) {
            setChanged()
        }
    }

    private val inventoryLazy = LazyOptional.of { inventory }

    override val droppedInventory
        get() = inventory

    private val outletSide: Direction
        get() = blockState.getValue(HorizontalDirectionalBlock.FACING)

    private var progress = 0.0

    @ServerOnly
    override fun serverTick() {
        cell.loadPower = LOAD_POWER
        cell.thermalFactor = THERMAL_FACTOR
        cell.isActive = roomForStones > 0

        if (cell.isActive && cell.processingSpeed > 0.0) {
            progress += cell.processingSpeed / TICKS_PER_STONE
            finishStones()
            setChanged()
        }

        data.progress = progress.toFloat()

        if (level!!.gameTime % DELIVERY_INTERVAL == 0L) {
            inventory.deliverItems(level!!, blockPos.relative(outletSide), outletSide, OUTPUT_SLOTS)
        }
    }

    private val roomForStones: Int
        get() = STONE.maxStackSize - inventory.getStackInSlot(OUTPUT_SLOT).count

    private fun finishStones() {
        val finished = progress.toInt()

        if (finished == 0) {
            return
        }

        progress -= finished

        val stored = inventory.getStackInSlot(OUTPUT_SLOT).count
        inventory.setStackInSlot(OUTPUT_SLOT, STONE.copyWithCount(stored + finished.coerceAtMost(roomForStones)))
    }

    @ClientOnly
    override fun animateClientTick(
        dt: Double,
        state: ClientState,
        processingDirection: ProcessingCell.ProcessingDirection,
        avSpeed: Double,
        level: Level
    ) {
        val random = level.random
        val stone = Vec3.atBottomCenterOf(blockPos).add(0.0, STONE_HEIGHT, 0.0)

        fun spread(size: Double) = Vec3(
            (random.nextDouble() - 0.5) * size, 0.0, (random.nextDouble() - 0.5) * size
        )

        if (random.nextDouble() < CHIP_RATE * avSpeed) {
            addScaledParticle(CHIP_PARTICLE, stone.add(spread(0.2)), spread(0.16).add(0.0, 0.08, 0.0), CHIP_SCALE)
        }

        if (random.nextDouble() < STEAM_RATE) {
            addScaledParticle(ParticleTypes.CLOUD, stone.add(spread(0.25)), Vec3(0.0, 0.03, 0.0), STEAM_SCALE)
        }
    }

    override fun <T : Any?> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> {
        if (cap == ForgeCapabilities.ITEM_HANDLER) {
            return inventoryLazy.cast()
        }

        return super.getCapability(cap, side)
    }

    override fun invalidateCaps() {
        super.invalidateCaps()
        inventoryLazy.invalidate()
    }

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(INVENTORY, inventory.serializeNBT())
        pTag.putDouble(PROGRESS, progress)
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        inventory.deserializeNBT(pTag.getCompound(INVENTORY))
        progress = pTag.getDouble(PROGRESS)
    }

    companion object {
        const val OUTPUT_SLOT = 0
        const val TICKS_PER_STONE = 20.0

        val LOAD_POWER: Quantity<Power> = Quantity(600.0, WATT)

        private const val THERMAL_FACTOR = 0.1
        private const val DELIVERY_INTERVAL = 4L
        private const val INVENTORY = "inventory"
        private const val PROGRESS = "progress"
        private const val STONE_HEIGHT = 0.73
        private const val CHIP_RATE = 0.9
        private const val CHIP_SCALE = 0.4f
        private const val STEAM_RATE = 0.12
        private const val STEAM_SCALE = 0.35f

        private val OUTPUT_SLOTS = listOf(OUTPUT_SLOT)
        private val STONE = ItemStack(Items.COBBLESTONE)
        private val CHIP_PARTICLE = BlockParticleOption(ParticleTypes.BLOCK, Blocks.COBBLESTONE.defaultBlockState())
    }
}

class CobblestoneGeneratorMenu private constructor(
    id: Int,
    playerInventory: Inventory,
    handler: ItemStackHandler,
    private val containerData: ProgressContainerData,
    private val access: ContainerLevelAccess
) : AbstractContainerMenu(Eln2Processing.COBBLESTONE_GENERATOR_MENU.get(), id), ProgressSupplierMenu {
    @ServerOnly
    constructor(entity: CobblestoneGeneratorBlockEntity<*>, id: Int, playerInventory: Inventory) : this(
        id,
        playerInventory,
        entity.inventory,
        entity.data,
        ContainerLevelAccess.create(entity.level!!, entity.blockPos)
    )

    @ClientOnly
    constructor(id: Int, playerInventory: Inventory) : this(
        id,
        playerInventory,
        ItemStackHandler(1),
        ProgressContainerData(),
        ContainerLevelAccess.NULL
    )

    init {
        addSlot(
            SlotItemHandlerWithPlacePredicate(handler, CobblestoneGeneratorBlockEntity.OUTPUT_SLOT, OUTPUT_X, OUTPUT_Y) {
                false
            }
        )

        addDataSlots(containerData)

        ContainerHelper.addPlayerGrid(playerInventory, this::addSlot)
    }

    override fun getProgressForRender() = containerData.progress

    override fun stillValid(pPlayer: Player) = eln2StillValid<CobblestoneGeneratorBlock<*>>(access, pPlayer)

    override fun quickMoveStack(pPlayer: Player, pIndex: Int) = ContainerHelper.quickMove(slots, pPlayer, pIndex)

    companion object {
        private const val OUTPUT_X = 130
        private const val OUTPUT_Y = 35
    }
}
