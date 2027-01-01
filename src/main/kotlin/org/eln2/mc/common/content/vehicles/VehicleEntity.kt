package org.eln2.mc.common.content.vehicles

import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.core.NonNullList
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.NbtUtils
import net.minecraft.network.chat.Component
import net.minecraft.network.syncher.EntityDataAccessor
import net.minecraft.network.syncher.EntityDataSerializers
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import net.minecraft.tags.DamageTypeTags
import net.minecraft.tags.FluidTags
import net.minecraft.util.Mth
import net.minecraft.world.ContainerHelper
import net.minecraft.world.Containers
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.SimpleContainer
import net.minecraft.world.SimpleMenuProvider
import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityDimensions
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.Pose
import net.minecraft.world.entity.player.Player
import net.minecraft.world.entity.projectile.Projectile
import net.minecraft.world.entity.vehicle.DismountHelper
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.Level
import net.minecraft.world.level.gameevent.GameEvent
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.EntityHitResult
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.entity.PartEntity
import net.minecraftforge.event.ForgeEventFactory
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.FluidUtil
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction
import net.minecraftforge.fluids.capability.templates.FluidTank
import org.ageseries.libage.data.*
import org.eln2.mc.ClientOnly
import org.eln2.mc.MODID
import org.eln2.mc.OnServerThread
import org.eln2.mc.client.dynamicLight.DynamicLightManager
import org.eln2.mc.client.dynamicLight.DynamicLightSource
import org.eln2.mc.client.vehicles.FuelLeak
import org.eln2.mc.client.vehicles.VehicleEngineSound
import org.eln2.mc.common.content.ScrewdriverItem
import org.eln2.mc.common.content.WrenchItem
import org.eln2.mc.common.content.fluid.ChemicalBottleItem
import org.eln2.mc.common.content.guns.ArmorMaterial
import org.eln2.mc.common.content.guns.ArmorPlate
import org.eln2.mc.common.content.guns.BallisticTarget
import org.eln2.mc.common.content.guns.SurfaceHit
import org.eln2.mc.common.content.guns.SurfaceStrike
import org.eln2.mc.common.content.modules.ContentManager
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2Vehicles
import org.eln2.mc.common.fluids.foundation.FluidFuelManager
import org.eln2.mc.mixin.InvokerProjectile
import java.util.Optional
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.tan

/**
 * @param normal The direction of the surface in the world.
 * @param armor The added plates, if the hit is on them.
 * */
private class VehicleHit(
    val collider: VehicleCollider,
    val fraction: Double,
    val normal: Vec3,
    val entry: VehicleSurfacePoint,
    val exit: VehicleSurfacePoint,
    val armor: MountedArmor?
)

class VehicleBoxEntity(parent: VehicleEntity, val box: VehicleBox) : PartEntity<VehicleEntity>(parent) {
    init {
        refreshDimensions()
    }

    override fun getDimensions(pPose: Pose): EntityDimensions = EntityDimensions.scalable(box.width, box.height)

    override fun defineSynchedData() { }

    override fun readAdditionalSaveData(pCompound: CompoundTag) { }

    override fun addAdditionalSaveData(pCompound: CompoundTag) { }

    override fun isPickable() = !parent.isRemoved

    override fun canBeHitByProjectile() = false

    override fun ignoreExplosion() = true

    override fun shouldBeSaved() = false

    override fun `is`(pEntity: Entity) = this === pEntity || parent === pEntity

    override fun getPickResult(): ItemStack = parent.pickResult

    override fun interact(pPlayer: Player, pHand: InteractionHand) = parent.interact(pPlayer, pHand)

    override fun hurt(pSource: DamageSource, pAmount: Float) = parent.hurt(pSource, pAmount)
}

abstract class VehicleEntity(
    type: EntityType<out VehicleEntity>, level: Level, val options: VehicleOptions
) : Entity(type, level), BallisticTarget {
    val tank = FluidTank(options.tankCapacity) {
        options.fuel.accepts(it.fluid)
    }

    val trunk = object : SimpleContainer(TRUNK_SIZE) {
        override fun stillValid(pPlayer: Player) = !this@VehicleEntity.isRemoved &&
            pPlayer.distanceToSqr(this@VehicleEntity) < TRUNK_REACH * TRUNK_REACH
    }

    val partHealth = VehicleParts(options.parts)

    val marks = VehicleMarks()

    val armor = VehicleArmor(options.armor)

    private val boxes = options.boxes.map { VehicleBoxEntity(this, it) }

    var speed = 0.0

    var fuelEnergy = Quantity<Energy>(0.0)
        private set

    protected var turnedDegrees = 0.0f
    private var lastPosition: Vec3? = null
    private var interpolationSteps = 0
    private var interpolationTarget = Vec3.ZERO
    private var interpolationYaw = 0.0
    private var struckCollider: VehicleHit? = null

    @ClientOnly
    private var viewTilt = 0.0f

    @ClientOnly
    private var drivenTicks = 0

    @ClientOnly
    private var sound: VehicleEngineSound? = null

    @ClientOnly
    private val headlights = ArrayList<DynamicLightSource>()

    init {
        blocksBuilding = true
        setId(ENTITY_COUNTER.getAndAdd(boxes.size + 1) + 1)
    }

    val isEngineRunning: Boolean get() = entityData.get(ENGINE_RUNNING)
    val isIgnitionOn: Boolean get() = entityData.get(IGNITION)
    val areHeadlightsOn: Boolean get() = entityData.get(HEADLIGHTS)
    val fuelLevel: Double get() = entityData.get(FUEL_AMOUNT) / options.tankCapacity.toDouble()
    val isBroken get() = partHealth.isBroken
    val isFlooded get() = getFluidHeight(FluidTags.WATER) > FLOODING_DEPTH

    val jumperPedestal: BlockPos? get() = entityData.get(JUMPER_PEDESTAL).orElse(null)
    val generatorLoad: Double get() = entityData.get(GENERATOR_LOAD).toDouble()

    open val engineLoad get() = 0.0

    protected open val engineStrength get() = 1.0

    val heading: Vec3
        get() {
            val yaw = Math.toRadians(yRot.toDouble())

            return Vec3(-sin(yaw), 0.0, cos(yaw))
        }

    protected abstract fun simulate(controls: VehicleControls?)

    protected abstract fun follow()

    protected abstract fun engineWork(controls: VehicleControls?): Double

    protected open fun animate(movement: Vec3) { }

    protected open fun onServerTick(controls: VehicleControls?) { }

    protected open fun onArmorChanged() { }

    /**
     * Called on both sides after every step, with the way in blocks.
     * */
    protected open fun onMoved(movement: Vec3) { }

    open fun restPose() = VehiclePose.LEVEL

    open fun poseAt(partialTick: Float) = VehiclePose.LEVEL

    open fun viewPoseAt(partialTick: Float) = poseAt(partialTick)

    @ClientOnly
    protected open fun chasePose() = viewPoseAt(1.0f)

    open fun readControls(): VehicleControls? = controllingPassenger?.let {
        VehicleControls(it.zza.toDouble().coerceIn(-1.0, 1.0), it.xxa.toDouble().coerceIn(-1.0, 1.0))
    }

    override fun defineSynchedData() {
        entityData.define(ENGINE_RUNNING, false)
        entityData.define(IGNITION, false)
        entityData.define(HEADLIGHTS, false)
        entityData.define(FUEL_AMOUNT, 0)
        entityData.define(PARTS, CompoundTag())
        entityData.define(MARKS, CompoundTag())
        entityData.define(ARMOR, CompoundTag())
        entityData.define(SEATS, CompoundTag())
        entityData.define(JUMPER_PEDESTAL, Optional.empty())
        entityData.define(GENERATOR_LOAD, 0.0f)
    }

    override fun onSyncedDataUpdated(pKey: EntityDataAccessor<*>) {
        super.onSyncedDataUpdated(pKey)

        if (!level().isClientSide) {
            return
        }

        when (pKey) {
            PARTS -> partHealth.load(entityData.get(PARTS))
            MARKS -> marks.load(entityData.get(MARKS))

            ARMOR -> {
                armor.load(entityData.get(ARMOR))
                onArmorChanged()
            }
        }
    }

    override fun isMultipartEntity() = true

    override fun getParts(): Array<PartEntity<*>> = boxes.toTypedArray()

    override fun setId(pId: Int) {
        super.setId(pId)
        boxes.forEachIndexed { index, box -> box.id = pId + index + 1 }
    }

    override fun tick() {
        super.tick()

        val controls = readControls()

        turnedDegrees = 0.0f
        interpolate()

        if (isControlledByLocalInstance) {
            simulate(controls)
        }
        else {
            deltaMovement = Vec3.ZERO
            follow()
        }

        val movement = position().subtract(lastPosition ?: position())

        lastPosition = position()
        onMoved(movement)

        if (!isControlledByLocalInstance) {
            speed += (movement.dot(heading) / TICK - speed) * SPEED_SMOOTHING
        }

        moveBoxes()

        if (level().isClientSide) {
            animate(movement)
            showEffects(controls)
        }
        else {
            runEngine(controls)
            leakFuel()
            catchProjectiles()
            onServerTick(controls)
        }

        checkInsideBlocks()
    }

    private fun moveBoxes() {
        val direction = heading

        boxes.forEach {
            it.xo = it.x
            it.yo = it.y
            it.zo = it.z
            it.setPos(x + direction.x * it.box.offset, y, z + direction.z * it.box.offset)
        }
    }

    private fun interpolate() {
        if (isControlledByLocalInstance) {
            interpolationSteps = 0
            syncPacketPositionCodec(x, y, z)
        }

        if (interpolationSteps > 0) {
            val fraction = 1.0 / interpolationSteps
            val yawChange = Mth.wrapDegrees(interpolationYaw - yRot) * fraction

            turnedDegrees = yawChange.toFloat()
            yRot += turnedDegrees
            setPos(position().lerp(interpolationTarget, fraction))
            interpolationSteps--
        }
    }

    override fun lerpTo(
        pX: Double, pY: Double, pZ: Double, pYaw: Float, pPitch: Float, pPosRotationIncrements: Int, pTeleport: Boolean
    ) {
        interpolationTarget = Vec3(pX, pY, pZ)
        interpolationYaw = pYaw.toDouble()
        interpolationSteps = INTERPOLATION_STEPS
    }

    @OnServerThread
    private fun runEngine(controls: VehicleControls?) {
        val pedestal = holdJumperCables()

        if (!isIgnitionOn || isFlooded || isBroken) {
            entityData.set(ENGINE_RUNNING, false)
            updateGeneratorLoad(null)
            updateFuelAmount()
            return
        }

        val work = max(engineWork(controls), 0.0) + generatorWork(pedestal)
        val heat = (work / options.efficiency + !options.idlePower) * TICK

        while (!fuelEnergy < heat && !tank.isEmpty) {
            val fuel = FluidFuelManager.getFuel(tank.fluid.fluid)
                ?: break

            fuelEnergy += Quantity(!fuel.heatingValue * tank.drain(1, FluidAction.EXECUTE).amount, JOULE)
        }

        val isRunning = !fuelEnergy >= heat

        if (isRunning) {
            fuelEnergy -= Quantity(heat, JOULE)
        }

        entityData.set(ENGINE_RUNNING, isRunning)
        updateFuelAmount()

        if (!isRunning) {
            updateGeneratorLoad(null)
            return
        }

        updateGeneratorLoad(pedestal)
        options.generator?.let { pedestal?.cell?.offerSupply(VehicleSupply(it, engineStrength)) }
    }

    private fun generatorWork(pedestal: JumperPedestalBlockEntity?): Double {
        val generator = options.generator

        if (generator == null || pedestal == null) {
            return 0.0
        }

        return !pedestal.cell.generatedPower / generator.efficiency
    }

    @OnServerThread
    private fun updateGeneratorLoad(pedestal: JumperPedestalBlockEntity?) {
        val load = pedestal?.cell?.engineLoad ?: 0.0

        entityData.set(GENERATOR_LOAD, (round(load * GENERATOR_LOAD_STEPS) / GENERATOR_LOAD_STEPS).toFloat())
    }

    fun distanceToJumperPedestal(position: BlockPos): Double {
        val generator = options.generator
            ?: return Double.POSITIVE_INFINITY

        return toWorld(generator.clampCenter).distanceTo(Vec3.atCenterOf(position))
    }

    @OnServerThread
    fun connectJumperCables(position: BlockPos) {
        entityData.set(JUMPER_PEDESTAL, Optional.of(position.immutable()))
        playVehicleSound(SoundEvents.CHAIN_PLACE, 1.0f, 1.3f)
    }

    @OnServerThread
    fun releaseJumperCables() {
        if (jumperPedestal == null) {
            return
        }

        entityData.set(JUMPER_PEDESTAL, Optional.empty())
        playVehicleSound(SoundEvents.CHAIN_BREAK, 1.0f, 1.3f)
    }

    /**
     * Finds the pedestal that the jumper cables lead to, or takes the clamps off if it is gone or too far away.
     * */
    @OnServerThread
    private fun holdJumperCables(): JumperPedestalBlockEntity? {
        val position = jumperPedestal
            ?: return null

        if (isBroken || distanceToJumperPedestal(position) > !Eln2Vehicles.JUMPER_PEDESTAL_OPTIONS.releaseDistance) {
            releaseJumperCables()
            return null
        }

        if (!level().isLoaded(position)) {
            return null
        }

        val pedestal = level().getBlockEntity(position) as? JumperPedestalBlockEntity

        if (pedestal == null || !pedestal.claim(this)) {
            releaseJumperCables()
            return null
        }

        return pedestal.takeIf { it.hasCell }
    }

    @OnServerThread
    private fun leakFuel() {
        val condition = partHealth.fraction(VehiclePartOptions.FUEL_TANK)

        if (condition < LEAK_CONDITION && !tank.isEmpty && tickCount % LEAK_INTERVAL == 0) {
            tank.drain(Mth.ceil((1.0 - condition) * MAXIMUM_LEAK), FluidAction.EXECUTE)
            updateFuelAmount()
        }
    }

    @OnServerThread
    fun fillTank(fuel: FluidStack) {
        tank.fill(fuel, FluidAction.EXECUTE)
        updateFuelAmount()
    }

    private fun updateFuelAmount() {
        entityData.set(FUEL_AMOUNT, tank.fluidAmount)
    }

    @OnServerThread
    fun setIgnition(isOn: Boolean) {
        if (isOn == isIgnitionOn) {
            return
        }

        val canStart = !isBroken && !isFlooded && (!tank.isEmpty || !fuelEnergy > 0.0)

        entityData.set(IGNITION, isOn && !isBroken)

        if (!isOn) {
            playVehicleSound(SoundEvents.LEVER_CLICK, 0.6f, 0.7f)
        }
        else if (canStart) {
            playVehicleSound(Eln2Vehicles.STARTER_SOUND.get(), 1.0f, options.enginePitch.toFloat())
        }
        else {
            playVehicleSound(Eln2Vehicles.STARTER_FAILURE_SOUND.get(), 1.0f, options.enginePitch.toFloat())
        }
    }

    @OnServerThread
    fun setHeadlights(areOn: Boolean) {
        if (areOn != areHeadlightsOn) {
            entityData.set(HEADLIGHTS, areOn)
            playVehicleSound(SoundEvents.LEVER_CLICK, 0.4f, 1.6f)
        }
    }

    @OnServerThread
    protected fun playImpact() = playVehicleSound(Eln2Vehicles.PLATE_SOUND.get(), 1.2f, 0.7f)

    private fun playVehicleSound(sound: SoundEvent, volume: Float, pitch: Float) =
        level().playSound(null, x, y + 0.6, z, sound, soundSource, volume, pitch)

    fun toWorld(point: Vec3): Vec3 = rotateToWorld(point).add(position())

    protected fun rotateToWorld(vector: Vec3, direction: Vec3 = heading) = Vec3(
        direction.x * vector.z + direction.z * vector.x,
        vector.y,
        direction.z * vector.z - direction.x * vector.x
    )

    private fun toLocal(point: Vec3): Vec3 {
        val direction = heading
        val offset = point.subtract(position())

        return Vec3(
            offset.x * direction.z - offset.z * direction.x,
            offset.y,
            offset.x * direction.x + offset.z * direction.z
        )
    }

    private fun findColliderHits(start: Vec3, end: Vec3): List<VehicleHit> {
        val pose = restPose()
        val localStart = pose.undo(toLocal(start))
        val localEnd = pose.undo(toLocal(end))

        val solid = VehicleColliders.of(options.id).filter {
            it.part != VehiclePartOptions.WINDOWS || !partHealth.isDestroyed(it.part)
        }

        val mounted = armor.mounted.associateBy { it.collider }

        return VehicleColliders.clip(solid + mounted.keys, localStart, localEnd).map {
            VehicleHit(
                it.collider,
                it.fraction,
                rotateToWorld(pose.rotate(it.normal)),
                VehicleSurfacePoint(localStart.lerp(localEnd, it.fraction), it.normal),
                VehicleSurfacePoint(localStart.lerp(localEnd, it.exitFraction), it.exitNormal),
                mounted[it.collider]
            )
        }
    }

    private fun plateOf(hit: VehicleHit) =
        ArmorPlate(hit.collider.material, hit.collider.thickness, hit.normal, hit.armor?.strength ?: 1.0)

    override fun findSurfaces(start: Vec3, end: Vec3) = findColliderHits(start, end).map { hit ->
        SurfaceHit(start.lerp(end, hit.fraction), plateOf(hit)) { strike ->
            mark(hit, strike)

            if (hit.armor != null) {
                crack(hit.armor)
            }
            else {
                strike(hit.collider.part, strike.damage, strike.isPierced)
            }
        }
    }

    @OnServerThread
    private fun mark(hit: VehicleHit, strike: SurfaceStrike) {
        val material = hit.collider.material

        if (material == ArmorMaterial.Rubber) {
            return
        }

        val isCracked = material.isBrittle || material == ArmorMaterial.Glass

        val points = if (strike.isPierced) {
            listOf(hit.entry, hit.exit)
        }
        else {
            listOf(hit.entry)
        }

        points.forEach {
            marks.add(VehicleMark(it, strike.outcome, isCracked, VehicleMark.sizeOf(strike)))
        }

        synchronizeMarks()
    }

    private fun synchronizeMarks() {
        entityData.set(MARKS, marks.save())
    }

    private fun synchronizeArmor() {
        entityData.set(ARMOR, armor.save())
        onArmorChanged()
    }

    @OnServerThread
    private fun crack(armor: MountedArmor) {
        if (this.armor.crack(armor)) {
            marks.removeFrom(armor.collider)
            synchronizeMarks()
            playVehicleSound(SoundEvents.DEEPSLATE_BREAK, 1.2f, 1.1f)
        }

        synchronizeArmor()
    }

    /**
     * Finds the point on the vehicle that the player looks at, or the eyes of the player when they look past it.
     * */
    private fun lookedAtPoint(player: Player): Vec3 {
        val start = player.eyePosition
        val end = start.add(player.lookAngle.scale(LOOK_DISTANCE))

        return findColliderHits(start, end).firstOrNull()?.entry?.position ?: restPose().undo(toLocal(start))
    }

    @OnServerThread
    private fun mountArmor(player: Player, stack: ItemStack) {
        val count = armor.options.platesPerSlot
        val slot = armor.findFreeSlot(lookedAtPoint(player))

        if (slot == null) {
            player.displayClientMessage(Component.translatable("message.$MODID.vehicle.no_armor_slot"), true)
            return
        }

        if (stack.count < count) {
            player.displayClientMessage(Component.translatable("message.$MODID.vehicle.armor_plates", count), true)
            return
        }

        val plates = if (player.abilities.instabuild) {
            stack.copyWithCount(count)
        }
        else {
            stack.split(count)
        }

        armor.mount(slot, plates)
        synchronizeArmor()
        playVehicleSound(SoundEvents.ANVIL_USE, 0.4f, 1.4f)
    }

    @OnServerThread
    private fun unmountArmor(player: Player) {
        val mounted = armor.findMounted(lookedAtPoint(player))

        if (mounted == null) {
            player.displayClientMessage(Component.translatable("message.$MODID.vehicle.no_armor"), true)
            return
        }

        armor.remove(mounted)
        marks.removeFrom(mounted.collider)
        synchronizeArmor()
        synchronizeMarks()

        if (!player.abilities.instabuild) {
            player.inventory.placeItemBackInInventory(mounted.stack)
        }

        playVehicleSound(SoundEvents.ANVIL_USE, 0.4f, 1.1f)
    }

    @OnServerThread
    private fun strike(part: String, damage: Double, isPierced: Boolean) = damagePart(
        part,
        if (isPierced) {
            damage
        }
        else {
            damage * DENT_FACTOR
        }
    )

    @OnServerThread
    fun damagePart(part: String, amount: Double) {
        if (level().isClientSide || isRemoved) {
            return
        }

        val wasBroken = isBroken
        val isDestroyed = partHealth.damage(part, amount)

        entityData.set(PARTS, partHealth.save())

        if (isDestroyed && part == VehiclePartOptions.WINDOWS) {
            VehicleColliders.of(options.id).filter { it.part == part }.forEach { marks.removeFrom(it) }
            synchronizeMarks()
        }

        if (isDestroyed) {
            playVehicleSound(
                if (part == VehiclePartOptions.WINDOWS) {
                    SoundEvents.GLASS_BREAK
                }
                else {
                    SoundEvents.ITEM_BREAK
                },
                1.5f, 0.7f
            )
        }

        if (!wasBroken && isBroken) {
            breakDown()
        }
    }

    @OnServerThread
    private fun breakDown() {
        entityData.set(IGNITION, false)
        entityData.set(ENGINE_RUNNING, false)
        playVehicleSound(Eln2Vehicles.BREAKDOWN_SOUND.get(), 2.0f, 1.0f)

        val engine = toWorld(options.engine)

        (level() as ServerLevel).also {
            it.sendParticles(ParticleTypes.LARGE_SMOKE, engine.x, engine.y, engine.z, 40, 0.4, 0.3, 0.4, 0.03)
            it.sendParticles(ParticleTypes.LAVA, engine.x, engine.y, engine.z, 12, 0.3, 0.2, 0.3, 0.0)
        }
    }

    @OnServerThread
    private fun catchProjectiles() {
        val projectiles = level().getEntitiesOfClass(
            Projectile::class.java, boundingBoxForCulling.inflate(PROJECTILE_REACH)
        ) {
            it.isAlive && it.deltaMovement.lengthSqr() > MINIMUM_PROJECTILE_MOVEMENT && !isOwnProjectile(it)
        }

        projectiles.forEach(::catchProjectile)
    }

    private fun isOwnProjectile(projectile: Projectile) = projectile.owner?.let { hasIndirectPassenger(it) } == true

    @OnServerThread
    private fun catchProjectile(projectile: Projectile) {
        val start = projectile.position()
        val end = start.add(projectile.deltaMovement)
        val hit = findColliderHits(start, end).firstOrNull() ?: return
        val position = start.lerp(end, hit.fraction)

        val block = level().clip(
            ClipContext(start, position, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, projectile)
        )

        val isRiderCloser = passengers.any { passenger ->
            passenger.boundingBox.inflate(ARROW_MARGIN).clip(start, position).isPresent
        }

        if (block.type != HitResult.Type.MISS || isRiderCloser) {
            return
        }

        val result = EntityHitResult(this, position)

        if (ForgeEventFactory.onProjectileImpact(projectile, result)) {
            return
        }

        projectile.setPos(position.add(hit.normal.scale(SURFACE_CLEARANCE)))
        struckCollider = hit

        try {
            (projectile as InvokerProjectile).`eln2$hit`(result)
        } finally {
            struckCollider = null
        }
    }

    override fun canBeHitByProjectile() = false

    override fun hurt(pSource: DamageSource, pAmount: Float): Boolean {
        if (isInvulnerableTo(pSource) || isRemoved || level().isClientSide) {
            return false
        }

        val attacker = pSource.entity

        if (attacker != null && hasIndirectPassenger(attacker)) {
            return false
        }

        val collider = struckCollider

        gameEvent(GameEvent.ENTITY_DAMAGE, attacker)

        if (collider != null) {
            return absorbProjectile(collider, pSource, pAmount.toDouble())
        }

        if (attacker is Player && attacker.abilities.instabuild && pSource.directEntity === attacker) {
            kill()
            return true
        }

        if (pSource.`is`(DamageTypeTags.IS_EXPLOSION)) {
            options.parts.forEach { damagePart(it.id, pAmount * options.blastFactor) }
            return true
        }

        if (pAmount < MINIMUM_DAMAGE) {
            if (attacker is Player) {
                attacker.displayClientMessage(Component.translatable("message.$MODID.vehicle.pick_up"), true)
            }

            return false
        }

        val isStruck = pSource.directEntity != null

        if (isStruck) {
            playVehicleSound(SoundEvents.ANVIL_LAND, 0.3f, 1.6f)
        }

        damagePart(VehiclePartOptions.BODY, pAmount * options.meleeFactor)

        return isStruck
    }

    private fun absorbProjectile(hit: VehicleHit, source: DamageSource, amount: Double): Boolean {
        val direction = source.directEntity?.deltaMovement ?: hit.normal.reverse()
        val isPierced = ARROW_PENETRATION > !plateOf(hit).effectiveThickness(direction)

        playVehicleSound(Eln2Vehicles.PLATE_SOUND.get(), 0.7f, 1.3f)

        if (hit.armor == null) {
            strike(hit.collider.part, amount, isPierced)
        }

        return isPierced
    }

    override fun interact(pPlayer: Player, pHand: InteractionHand): InteractionResult {
        val stack = pPlayer.getItemInHand(pHand)

        if (hasIndirectPassenger(pPlayer)) {
            return InteractionResult.PASS
        }

        if (stack.item is WrenchItem) {
            if (!level().isClientSide) {
                useWrench(pPlayer)
            }

            return InteractionResult.sidedSuccess(level().isClientSide)
        }

        if (stack.item is ScrewdriverItem) {
            if (!level().isClientSide) {
                unmountArmor(pPlayer)
            }

            return InteractionResult.sidedSuccess(level().isClientSide)
        }

        if (armor.isPlate(stack)) {
            if (!level().isClientSide) {
                mountArmor(pPlayer, stack)
            }

            return InteractionResult.sidedSuccess(level().isClientSide)
        }

        val isFluidContainer = stack.item is ChemicalBottleItem ||
            !stack.isEmpty && FluidUtil.getFluidHandler(stack.copyWithCount(1)).isPresent

        if (isFluidContainer) {
            if (!level().isClientSide) {
                exchangeFuel(pPlayer, pHand)
            }

            return InteractionResult.sidedSuccess(level().isClientSide)
        }

        if (level().isClientSide) {
            return InteractionResult.SUCCESS
        }

        if (pPlayer.isSecondaryUseActive && options.hasTrunk) {
            pPlayer.openMenu(
                SimpleMenuProvider({ id, inventory, _ -> ChestMenu.threeRows(id, inventory, trunk) }, displayName)
            )

            return InteractionResult.CONSUME
        }

        return if (pPlayer.startRiding(this)) {
            InteractionResult.CONSUME
        }
        else {
            InteractionResult.PASS
        }
    }

    @OnServerThread
    private fun exchangeFuel(player: Player, hand: InteractionHand) {
        val stack = player.getItemInHand(hand)
        val bottle = stack.item as? ChemicalBottleItem
        val contained = bottle?.createFluidStack() ?: FluidUtil.getFluidContained(stack).orElse(null)
        val previousAmount = tank.fluidAmount

        if (bottle != null) {
            bottle.emptyInto(tank, player, hand)
        }
        else {
            FluidUtil.interactWithFluidHandler(player, hand, tank)
        }

        updateFuelAmount()

        val message = when {
            tank.fluidAmount != previousAmount -> {
                playVehicleSound(Eln2Vehicles.REFUEL_SOUND.get(), 1.0f, (0.85 + 0.4 * fuelLevel).toFloat())
                Component.translatable("message.$MODID.vehicle.fuel", tank.fluidAmount, tank.capacity)
                    .withStyle(ChatFormatting.GREEN)
            }

            contained == null || contained.isEmpty -> Component.translatable("message.$MODID.vehicle.empty")

            !tank.isFluidValid(contained) -> {
                Component.translatable("message.$MODID.vehicle.wrong_fuel.${options.fuel.id}")
                    .withStyle(ChatFormatting.RED)
            }

            contained.amount > tank.capacity -> {
                Component.translatable("message.$MODID.vehicle.container_too_large", tank.capacity)
                    .withStyle(ChatFormatting.RED)
            }

            else -> Component.translatable("message.$MODID.vehicle.full", tank.fluidAmount, tank.capacity)
        }

        if (tank.fluidAmount == previousAmount) {
            playVehicleSound(SoundEvents.LEVER_CLICK, 0.5f, 0.6f)
        }

        player.displayClientMessage(message, true)
    }

    @OnServerThread
    private fun useWrench(player: Player) {
        if (player.isSecondaryUseActive) {
            if (passengers.isNotEmpty()) {
                player.displayClientMessage(Component.translatable("message.$MODID.vehicle.occupied"), true)
                return
            }

            spawnAtLocation(createItem())
            playVehicleSound(SoundEvents.ANVIL_USE, 0.5f, 1.3f)
            kill()
            return
        }

        if (!partHealth.isDamaged && marks.all.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.$MODID.vehicle.intact"), true)
            return
        }

        if (!takeRepairMaterial(player)) {
            player.displayClientMessage(
                Component.translatable(
                    "message.$MODID.vehicle.repair_material", Eln2Ingredients.STEEL_PLATE.get().description
                ),
                true
            )
            return
        }

        partHealth.repair(REPAIR_HEALTH)
        entityData.set(PARTS, partHealth.save())
        repairMarks()
        playVehicleSound(SoundEvents.ANVIL_USE, 0.4f, 1.6f)

        player.displayClientMessage(
            Component.translatable("message.$MODID.vehicle.repaired", "%.0f".format(partHealth.condition * 100.0)), true
        )
    }

    @OnServerThread
    private fun repairMarks() {
        if (partHealth.isDamaged) {
            marks.removeOldest(MARKS_PER_REPAIR)
        }
        else {
            marks.clear()
        }

        synchronizeMarks()
    }

    private fun takeRepairMaterial(player: Player): Boolean {
        if (player.abilities.instabuild) {
            return true
        }

        val plate = Eln2Ingredients.STEEL_PLATE.get()
        val tag = ContentManager.tagForItem(plate)

        val stack = player.inventory.items.firstOrNull { it.`is`(plate) || (tag != null && it.`is`(tag)) }
            ?: return false

        stack.shrink(1)

        return true
    }

    fun seatOf(passenger: Entity): Int {
        val seats = entityData.get(SEATS)

        return options.seats.indices.firstOrNull { seats.contains("$it") && seats.getInt("$it") == passenger.id }
            ?: passengers.indexOf(passenger).coerceIn(options.seats.indices)
    }

    private fun changeSeats(change: (CompoundTag) -> Unit) =
        entityData.set(SEATS, entityData.get(SEATS).copy().also(change))

    override fun addPassenger(pPassenger: Entity) {
        super.addPassenger(pPassenger)

        if (!level().isClientSide) {
            changeSeats { seats ->
                options.seats.indices.firstOrNull { !seats.contains("$it") }?.let { seats.putInt("$it", pPassenger.id) }
            }
        }
    }

    override fun removePassenger(pPassenger: Entity) {
        super.removePassenger(pPassenger)

        if (!level().isClientSide) {
            changeSeats { seats ->
                options.seats.indices
                    .filter { seats.contains("$it") && seats.getInt("$it") == pPassenger.id }
                    .forEach { seats.remove("$it") }
            }
        }

        if (pPassenger is Player && pPassenger.isLocalPlayer) {
            viewTilt = 0.0f
        }
    }

    fun canShoot(passenger: Entity) = options.seats[seatOf(passenger)].canShoot

    override fun getControllingPassenger(): LivingEntity? = passengers.firstOrNull { seatOf(it) == 0 } as? Player

    override fun canAddPassenger(pPassenger: Entity) = passengers.size < options.seats.size

    protected fun eyesOf(passenger: Entity): Vec3 =
        options.seats[seatOf(passenger)].position.add(0.0, passenger.myRidingOffset + passenger.eyeHeight, 0.0)

    override fun positionRider(pPassenger: Entity, pCallback: MoveFunction) {
        if (!hasPassenger(pPassenger)) {
            return
        }

        val eyeHeight = pPassenger.eyeHeight.toDouble()
        val seat = toWorld(viewPoseAt(1.0f).transform(eyesOf(pPassenger)).subtract(0.0, eyeHeight, 0.0))

        pCallback.accept(pPassenger, seat.x, seat.y, seat.z)
        pPassenger.yRot += turnedDegrees
        pPassenger.yHeadRot += turnedDegrees
        clampRotation(pPassenger)

        if (pPassenger is Player && pPassenger.isLocalPlayer) {
            tiltView(pPassenger)
        }
    }

    @ClientOnly
    private fun tiltView(player: Player) {
        val relativeYaw = Math.toRadians((player.yRot - yRot).toDouble())

        val pose = if (Minecraft.getInstance().options.cameraType.isFirstPerson) {
            viewPoseAt(1.0f)
        }
        else {
            chasePose()
        }

        val tilt = Math.toDegrees(pose.viewPitch(relativeYaw)).toFloat()

        player.xRot = Mth.clamp(player.xRot + tilt - viewTilt, -90.0f, 90.0f)
        viewTilt = tilt
    }

    private fun clampRotation(passenger: Entity) {
        passenger.setYBodyRot(yRot)

        val limit = if (canShoot(passenger)) {
            FREE_HEAD_ANGLE
        }
        else {
            options.maxHeadAngle
        }

        val angle = Mth.wrapDegrees(passenger.yRot - yRot)
        val excess = Mth.clamp(angle, -limit, limit) - angle

        passenger.yRotO += excess
        passenger.yRot += excess
        passenger.yHeadRot = passenger.yRot
    }

    override fun onPassengerTurned(pEntityToUpdate: Entity) {
        clampRotation(pEntityToUpdate)
    }

    override fun getDismountLocationForPassenger(pPassenger: LivingEntity): Vec3 {
        for (side in listOf(options.dismountDistance, -options.dismountDistance)) {
            val target = toWorld(Vec3(side, 0.0, 0.0))

            for (height in 1 downTo -1) {
                val position = BlockPos.containing(target.x, y + height, target.z)
                val floorHeight = level().getBlockFloorHeight(position)

                if (!DismountHelper.isBlockFloorValid(floorHeight)) {
                    continue
                }

                val location = Vec3(target.x, position.y + floorHeight, target.z)

                for (pose in pPassenger.dismountPoses) {
                    if (DismountHelper.canDismountTo(level(), location, pPassenger, pose)) {
                        pPassenger.pose = pose
                        return location
                    }
                }
            }
        }

        return super.getDismountLocationForPassenger(pPassenger)
    }

    @ClientOnly
    private fun updateHeadlights() {
        if (!areHeadlightsOn) {
            removeHeadlights()
            return
        }

        if (headlights.isEmpty()) {
            options.headlights.lamps.mapTo(headlights) { lamp ->
                DynamicLightManager.createLightSource(
                    poseUpdater = { headlightPose(lamp, it) },
                    intensity = options.headlights.intensity,
                    range = options.headlights.range,
                    halfAngleDeg = options.headlights.halfAngle,
                    ownerEntity = this
                )
            }
        }
    }

    @ClientOnly
    private fun headlightPose(lamp: Vec3, partialTick: Float): Pair<Vec3, Vec3> {
        val yaw = Math.toRadians(getViewYRot(partialTick).toDouble())
        val pose = poseAt(partialTick)
        val direction = Vec3(-sin(yaw), 0.0, cos(yaw))

        return Pair(
            getPosition(partialTick).add(rotateToWorld(pose.transform(lamp), direction)),
            direction.add(0.0, tan(pose.pitch) - options.headlights.drop, 0.0).normalize()
        )
    }

    @ClientOnly
    private fun removeHeadlights() {
        headlights.forEach { DynamicLightManager.removeLightSource(it) }
        headlights.clear()
    }

    override fun onClientRemoval() {
        super.onClientRemoval()
        removeHeadlights()
        fuelLeak?.clear()
    }

    @ClientOnly
    private fun showEffects(controls: VehicleControls?) {
        updateHeadlights()

        if (isEngineRunning) {
            if (sound?.isStopped != false) {
                sound = VehicleEngineSound(this).also { Minecraft.getInstance().soundManager.queueTickingSound(it) }
            }

            if (random.nextDouble() < 0.1 + 0.4 * max(abs(controls?.throttle ?: 0.0), generatorLoad)) {
                emit(options.exhaust, heading.scale(-0.05).add(0.0, 0.02, 0.0), false)
            }
        }

        showDamage()
        showStatus()
    }

    @ClientOnly
    private var fuelLeak: FuelLeak? = null

    @ClientOnly
    private fun showDamage() {
        val condition = partHealth.condition

        if (condition < SMOKE_CONDITION && random.nextDouble() < SMOKE_CONDITION - condition) {
            emit(options.engine, Vec3(0.0, 0.05, 0.0), true)
        }

        if (isBroken && random.nextInt(6) == 0) {
            val engine = toWorld(options.engine)

            level().addParticle(ParticleTypes.SMALL_FLAME, engine.x, engine.y, engine.z, 0.0, 0.03, 0.0)
        }

        val isLeaking = fuelLevel > 0.0 && partHealth.fraction(VehiclePartOptions.FUEL_TANK) < LEAK_CONDITION

        if (isLeaking && random.nextInt(4) == 0) {
            val leak = fuelLeak ?: FuelLeak().also { fuelLeak = it }

            leak.drip(toWorld(options.exhaust))
        }

        fuelLeak?.tick()
    }

    @ClientOnly
    private fun emit(point: Vec3, velocity: Vec3, isThick: Boolean) {
        val position = toWorld(point)

        val particle = if (isThick) {
            ParticleTypes.LARGE_SMOKE
        }
        else {
            ParticleTypes.SMOKE
        }

        level().addParticle(particle, position.x, position.y, position.z, velocity.x, velocity.y, velocity.z)
    }

    @ClientOnly
    private fun showStatus() {
        val player = Minecraft.getInstance().player

        if (player == null || controllingPassenger != player) {
            drivenTicks = 0
            return
        }

        if (drivenTicks++ > HINT_TICKS && drivenTicks % 4 == 0) {
            player.displayClientMessage(createStatus(), true)
        }
    }

    private fun createStatus(): Component = when {
        isBroken -> Component.translatable("message.$MODID.vehicle.broken").withStyle(ChatFormatting.RED)
        isFlooded -> Component.translatable("message.$MODID.vehicle.flooded").withStyle(ChatFormatting.RED)
        !isIgnitionOn -> Component.translatable(
            "message.$MODID.vehicle.engine_off", Component.keybind("key.use")
        ).withStyle(ChatFormatting.YELLOW)
        !isEngineRunning -> Component.translatable("message.$MODID.vehicle.no_fuel").withStyle(ChatFormatting.RED)
        else -> createDrivingStatus()
    }

    protected open fun createDrivingStatus(): Component = Component.translatable(
        "message.$MODID.vehicle.status", "%.0f".format(abs(speed) * 3.6), "%.0f".format(fuelLevel * 100.0)
    )

    override fun remove(pReason: RemovalReason) {
        if (!level().isClientSide && pReason.shouldDestroy()) {
            releaseJumperCables()
            Containers.dropContents(level(), this, trunk)
        }

        super.remove(pReason)
    }

    abstract fun createStack(): ItemStack

    fun createItem() = createStack().also {
        if (!tank.isEmpty || !fuelEnergy > 0.0) {
            it.orCreateTag.put(VehicleItem.FUEL, saveFuel())
        }

        if (partHealth.isDamaged) {
            it.orCreateTag.put(VehicleItem.PARTS, partHealth.save())
        }

        if (marks.all.isNotEmpty()) {
            it.orCreateTag.put(VehicleItem.MARKS, marks.save())
        }

        if (armor.mounted.isNotEmpty()) {
            it.orCreateTag.put(VehicleItem.ARMOR, armor.save())
        }

        if (hasCustomName()) {
            it.hoverName = customName
        }
    }

    override fun getPickResult() = createItem()

    override fun causeFallDamage(pFallDistance: Float, pMultiplier: Float, pSource: DamageSource) =
        super.causeFallDamage(pFallDistance * SUSPENSION_FACTOR, pMultiplier, pSource)

    override fun getMovementEmission() = MovementEmission.NONE

    override fun isPickable() = !isRemoved

    override fun isPushable() = true

    override fun canBeCollidedWith() = true

    override fun getBoundingBoxForCulling(): AABB =
        boxes.fold(boundingBox) { bounds, box -> bounds.minmax(box.boundingBox) }.inflate(1.0)

    fun saveFuel() = CompoundTag().also {
        tank.writeToNBT(it)
        it.putDouble(FUEL_ENERGY, !fuelEnergy)
    }

    fun loadFuel(tag: CompoundTag) {
        tank.readFromNBT(tag)
        fuelEnergy = Quantity(tag.getDouble(FUEL_ENERGY), JOULE)
        updateFuelAmount()
    }

    fun loadParts(tag: CompoundTag) {
        partHealth.load(tag)
        entityData.set(PARTS, partHealth.save())
    }

    fun loadMarks(tag: CompoundTag) {
        marks.load(tag)
        synchronizeMarks()
    }

    fun loadArmor(tag: CompoundTag) {
        armor.load(tag)
        synchronizeArmor()
    }

    override fun addAdditionalSaveData(pCompound: CompoundTag) {
        val items = NonNullList.withSize(TRUNK_SIZE, ItemStack.EMPTY)

        for (slot in 0 until TRUNK_SIZE) {
            items[slot] = trunk.getItem(slot)
        }

        pCompound.put(TRUNK, ContainerHelper.saveAllItems(CompoundTag(), items))
        pCompound.put(VehicleItem.FUEL, saveFuel())
        pCompound.put(VehicleItem.PARTS, partHealth.save())
        pCompound.put(VehicleItem.MARKS, marks.save())
        pCompound.put(VehicleItem.ARMOR, armor.save())
        pCompound.putBoolean(SAVED_IGNITION, isIgnitionOn)
        pCompound.putBoolean(SAVED_HEADLIGHTS, areHeadlightsOn)
        jumperPedestal?.let { pCompound.put(SAVED_JUMPER_PEDESTAL, NbtUtils.writeBlockPos(it)) }
    }

    override fun readAdditionalSaveData(pCompound: CompoundTag) {
        val items = NonNullList.withSize(TRUNK_SIZE, ItemStack.EMPTY)

        ContainerHelper.loadAllItems(pCompound.getCompound(TRUNK), items)

        for (slot in 0 until TRUNK_SIZE) {
            trunk.setItem(slot, items[slot])
        }

        loadFuel(pCompound.getCompound(VehicleItem.FUEL))
        loadParts(pCompound.getCompound(VehicleItem.PARTS))
        loadMarks(pCompound.getCompound(VehicleItem.MARKS))
        loadArmor(pCompound.getCompound(VehicleItem.ARMOR))
        entityData.set(IGNITION, pCompound.getBoolean(SAVED_IGNITION))
        entityData.set(HEADLIGHTS, pCompound.getBoolean(SAVED_HEADLIGHTS))

        if (pCompound.contains(SAVED_JUMPER_PEDESTAL)) {
            val pedestal = NbtUtils.readBlockPos(pCompound.getCompound(SAVED_JUMPER_PEDESTAL))

            entityData.set(JUMPER_PEDESTAL, Optional.of(pedestal))
        }
    }

    companion object {
        private val ENGINE_RUNNING: EntityDataAccessor<Boolean> =
            SynchedEntityData.defineId(VehicleEntity::class.java, EntityDataSerializers.BOOLEAN)

        private val IGNITION: EntityDataAccessor<Boolean> =
            SynchedEntityData.defineId(VehicleEntity::class.java, EntityDataSerializers.BOOLEAN)

        private val HEADLIGHTS: EntityDataAccessor<Boolean> =
            SynchedEntityData.defineId(VehicleEntity::class.java, EntityDataSerializers.BOOLEAN)

        private val FUEL_AMOUNT: EntityDataAccessor<Int> =
            SynchedEntityData.defineId(VehicleEntity::class.java, EntityDataSerializers.INT)

        private val PARTS: EntityDataAccessor<CompoundTag> =
            SynchedEntityData.defineId(VehicleEntity::class.java, EntityDataSerializers.COMPOUND_TAG)

        private val MARKS: EntityDataAccessor<CompoundTag> =
            SynchedEntityData.defineId(VehicleEntity::class.java, EntityDataSerializers.COMPOUND_TAG)

        private val ARMOR: EntityDataAccessor<CompoundTag> =
            SynchedEntityData.defineId(VehicleEntity::class.java, EntityDataSerializers.COMPOUND_TAG)

        private val SEATS: EntityDataAccessor<CompoundTag> =
            SynchedEntityData.defineId(VehicleEntity::class.java, EntityDataSerializers.COMPOUND_TAG)

        private val JUMPER_PEDESTAL: EntityDataAccessor<Optional<BlockPos>> =
            SynchedEntityData.defineId(VehicleEntity::class.java, EntityDataSerializers.OPTIONAL_BLOCK_POS)

        private val GENERATOR_LOAD: EntityDataAccessor<Float> =
            SynchedEntityData.defineId(VehicleEntity::class.java, EntityDataSerializers.FLOAT)

        const val TICK = 0.05
        const val REPAIR_HEALTH = 30.0
        private const val MARKS_PER_REPAIR = 6
        private const val LOOK_DISTANCE = 8.0
        const val TRUNK_SIZE = 27
        private const val TRUNK_REACH = 8.0
        private const val SPEED_SMOOTHING = 0.35
        private const val INTERPOLATION_STEPS = 5
        private const val FLOODING_DEPTH = 0.8
        private const val LEAK_CONDITION = 0.6
        private const val LEAK_INTERVAL = 20
        private const val MAXIMUM_LEAK = 20.0
        private const val DENT_FACTOR = 0.15
        private const val MINIMUM_DAMAGE = 1.5f
        private const val ARROW_PENETRATION = 0.0015
        private const val ARROW_MARGIN = 0.3
        private const val PROJECTILE_REACH = 5.0
        private const val MINIMUM_PROJECTILE_MOVEMENT = 0.16
        private const val SURFACE_CLEARANCE = 0.02
        private const val SMOKE_CONDITION = 0.5
        private const val SUSPENSION_FACTOR = 0.5f
        private const val FREE_HEAD_ANGLE = 180.0f
        private const val HINT_TICKS = 60
        private const val TRUNK = "trunk"
        private const val FUEL_ENERGY = "fuelEnergy"
        private const val SAVED_IGNITION = "ignition"
        private const val SAVED_HEADLIGHTS = "headlights"
        private const val SAVED_JUMPER_PEDESTAL = "jumperPedestal"
        private const val GENERATOR_LOAD_STEPS = 50.0
    }
}
