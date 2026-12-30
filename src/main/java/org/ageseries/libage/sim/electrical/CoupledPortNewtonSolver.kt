package org.ageseries.libage.sim.electrical

import java.util.Arrays
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

internal class CoupledPortNewtonSolver(private val simulation: ElectricalSimulation) {
    private companion object {
        private const val FORWARD_ATTEMPTS = 4
        private const val FORWARD_STEPS = 24
        private const val RUNAWAY_FACTOR = 1000.0
    }

    private val consumers = simulation.powerConsumers
    private val sources = simulation.powerSources
    private val consumerCount = consumers.size
    private val sourceCount = sources.size

    private val portCount: Int
    private val portNodeP: IntArray
    private val portNodeN: IntArray
    private val consumerPort: IntArray
    private val consumerSign: DoubleArray
    private val sourcePort: IntArray
    private val sourceSign: DoubleArray
    private val portConsumers: Array<IntArray>
    private val portSources: Array<IntArray>

    private val zBase: DoubleArray
    private var zBaseGeneration = -1L
    private val zMat: DoubleArray
    private val portGN: DoubleArray
    private val aRowMax: DoubleArray
    private val zRowMax: DoubleArray
    private var cacheValid = false

    private val vInit: DoubleArray
    private val iNInit: DoubleArray
    private val v0: DoubleArray
    private val rVScale: DoubleArray

    private val vCur: DoubleArray
    private val vTry: DoubleArray
    private val iSrcCur: DoubleArray
    private val iSrcTry: DoubleArray
    private val iSrcProj: DoubleArray
    private val vBest: DoubleArray
    private val iSrcBest: DoubleArray
    private val initPinnedSrc: BooleanArray
    private val initVTarget: DoubleArray

    private val iNet: DoubleArray
    private val iEff: DoubleArray
    private val rV: DoubleArray
    private val cSrc: DoubleArray
    private val gSrc: DoubleArray
    private val cNet: DoubleArray
    private val gNet: DoubleArray
    private val gTotal: DoubleArray
    private val rhsU: DoubleArray
    private val jacU: DoubleArray
    private val dvStep: DoubleArray
    private val diSrcStep: DoubleArray
    private val meritWindow = DoubleArray(4)
    private val denseLu: DenseLu

    private val lmDim: Int
    private var lmRes = DoubleArray(0)
    private var lmJac = DoubleArray(0)
    private var lmNormal = DoubleArray(0)
    private var lmRhs = DoubleArray(0)
    private var lmStep = DoubleArray(0)
    private var lmDenseLu: DenseLu? = null
    private var vHomSave = DoubleArray(0)
    private var iSrcHomSave = DoubleArray(0)

    private var evalMaxRel = 0.0
    private var evalMerit = 0.0
    private var evalMaxSrcPErr = 0.0
    private var lsBestMerit = 0.0
    private var lsBestAlpha = 0.0
    private var lsBestUsedProj = false
    private var passConverged = false
    private var passIters = 0
    private var bestMerit = Double.MAX_VALUE
    private var bestMaxRel = Double.MAX_VALUE
    private var bestMaxSrcPErr = Double.MAX_VALUE
    private var powerScale = 1.0
    private var hasPrevSolution = false
    private var hasReversedCandidate = false
    private val vReversed: DoubleArray
    private val iSrcReversed: DoubleArray
    private val vForward: DoubleArray

    var lastNewtonIterations = 0
        private set

    var lastMaxPowerResidual = 0.0
        private set

    init {
        val portKeyToIdx = LinkedHashMap<Long, Int>()
        val pList = ArrayList<Int>()
        val nList = ArrayList<Int>()
        consumerPort = IntArray(consumerCount)
        consumerSign = DoubleArray(consumerCount)
        sourcePort = IntArray(sourceCount)
        sourceSign = DoubleArray(sourceCount)

        fun internPort(nodeP: ElectricalNode, nodeN: ElectricalNode): Pair<Int, Double> {
            val idP = if (nodeP.isGround) -1 else nodeP.id
            val idN = if (nodeN.isGround) -1 else nodeN.id
            val hi: Int
            val lo: Int
            val sign: Double

            if (idP >= idN) {
                hi = idP
                lo = idN
                sign = 1.0
            }
            else {
                hi = idN
                lo = idP
                sign = -1.0
            }

            val key = ((hi + 1).toLong() shl 32) or ((lo + 1).toLong() and 0xFFFFFFFFL)
            var idx = portKeyToIdx[key]

            if (idx == null) {
                idx = pList.size
                portKeyToIdx[key] = idx
                pList.add(hi)
                nList.add(lo)
            }

            return idx to sign
        }

        val cBuckets = ArrayList<ArrayList<Int>>()
        val sBuckets = ArrayList<ArrayList<Int>>()

        for (i in 0 until consumerCount) {
            val consumer = consumers[i]
            val (u, sign) = internPort(consumer.positive.node, consumer.negative.node)
            consumerPort[i] = u
            consumerSign[i] = sign

            while (cBuckets.size <= u) {
                cBuckets.add(ArrayList())
                sBuckets.add(ArrayList())
            }

            cBuckets[u].add(i)
        }

        for (j in 0 until sourceCount) {
            val source = sources[j]
            val (u, sign) = internPort(source.positive.node, source.negative.node)
            sourcePort[j] = u
            sourceSign[j] = sign

            while (cBuckets.size <= u) {
                cBuckets.add(ArrayList())
                sBuckets.add(ArrayList())
            }

            sBuckets[u].add(j)
        }

        portCount = pList.size
        portNodeP = pList.toIntArray()
        portNodeN = nList.toIntArray()
        portConsumers = Array(portCount) { u -> cBuckets[u].toIntArray() }
        portSources = Array(portCount) { u -> sBuckets[u].toIntArray() }

        zBase = DoubleArray(portCount * portCount)
        zMat = DoubleArray(portCount * portCount)
        portGN = DoubleArray(portCount)
        aRowMax = DoubleArray(portCount)
        zRowMax = DoubleArray(portCount)
        vInit = DoubleArray(portCount)
        iNInit = DoubleArray(portCount)
        v0 = DoubleArray(portCount)
        rVScale = DoubleArray(portCount)

        vCur = DoubleArray(portCount)
        vTry = DoubleArray(portCount)
        iSrcCur = DoubleArray(sourceCount)
        iSrcTry = DoubleArray(sourceCount)
        iSrcProj = DoubleArray(sourceCount)
        vBest = DoubleArray(portCount)
        iSrcBest = DoubleArray(sourceCount)
        vReversed = DoubleArray(portCount)
        iSrcReversed = DoubleArray(sourceCount)
        vForward = DoubleArray(portCount)
        initPinnedSrc = BooleanArray(portCount)
        initVTarget = DoubleArray(portCount)

        iNet = DoubleArray(portCount)
        iEff = DoubleArray(portCount)
        rV = DoubleArray(portCount)
        cSrc = DoubleArray(sourceCount)
        gSrc = DoubleArray(sourceCount)
        cNet = DoubleArray(portCount)
        gNet = DoubleArray(portCount)
        gTotal = DoubleArray(portCount)
        rhsU = DoubleArray(portCount)
        jacU = DoubleArray(portCount * portCount)
        dvStep = DoubleArray(portCount)
        diSrcStep = DoubleArray(sourceCount)
        denseLu = DenseLu(max(1, portCount))
        lmDim = portCount + sourceCount
    }

    private fun ensureLmWorkspace(): DenseLu {
        val existing = lmDenseLu

        if (existing != null) {
            return existing
        }

        lmRes = DoubleArray(lmDim)
        lmJac = DoubleArray(lmDim * lmDim)
        lmNormal = DoubleArray(lmDim * lmDim)
        lmRhs = DoubleArray(lmDim)
        lmStep = DoubleArray(lmDim)
        val created = DenseLu(max(1, lmDim))
        lmDenseLu = created
        return created
    }

    fun invalidateMatrixCache() {
        cacheValid = false
    }

    private fun ensurePortMatrixCache() {
        if (cacheValid) {
            return
        }

        val uCount = portCount
        val spd = simulation.system.spdSolver

        if (spd.isDenseMode()) {
            spd.computePortImpedanceBase(portNodeP, portNodeN, zMat)
        }
        else {
            val generation = spd.baseFactorizationGeneration

            if (zBaseGeneration != generation) {
                spd.computePortImpedanceBase(portNodeP, portNodeN, zBase)
                zBaseGeneration = generation
            }

            spd.applyWoodburyToPortImpedance(portNodeP, portNodeN, zBase, zMat)
        }

        Arrays.fill(portGN, 0.0)

        for (i in 0 until consumerCount) {
            portGN[consumerPort[i]] += consumers[i].nortonConductance
        }

        for (j in 0 until sourceCount) {
            portGN[sourcePort[j]] += sources[j].nortonConductance
        }

        for (u in 0 until uCount) {
            val rowOff = u * uCount
            var rowMax = 0.0
            var zMax = 0.0

            for (k in 0 until uCount) {
                val zVal = zMat[rowOff + k]
                val absZ = abs(zVal)

                if (absZ > zMax) {
                    zMax = absZ
                }

                val delta = if (u == k) 1.0 else 0.0
                val aVal = abs(delta - zVal * portGN[k])

                if (aVal > rowMax) {
                    rowMax = aVal
                }
            }

            aRowMax[u] = max(1e-12, rowMax)
            zRowMax[u] = zMax
        }

        cacheValid = true
    }

    private fun consumerCurrent(consumer: PowerConsumer, potential: Double): Double {
        val targetPower = consumer.targetPower * powerScale

        if (targetPower <= 0.0 || potential <= 0.0) {
            return 0.0
        }

        val minResistance = max(1e-12, consumer.minEquivalentResistance)

        if (potential * potential <= targetPower * minResistance) {
            return potential / minResistance
        }

        return targetPower / potential
    }

    private fun consumerSlope(consumer: PowerConsumer, potential: Double): Double {
        val targetPower = consumer.targetPower * powerScale

        if (targetPower <= 0.0 || potential <= 0.0) {
            return 0.0
        }

        val minResistance = max(1e-12, consumer.minEquivalentResistance)

        if (potential * potential <= targetPower * minResistance) {
            return 1.0 / minResistance
        }

        return -targetPower / (potential * potential)
    }

    private fun sourceEffectivePower(source: PowerSource, potential: Double): Double {
        val targetPower = source.targetPower * powerScale

        if (targetPower < 1e-12) {
            return 0.0
        }

        val maxPotential = source.maxPotential
        val blendPotential = maxPotential * source.blendRegion

        if (potential <= blendPotential) {
            return targetPower
        }

        if (potential <= maxPotential) {
            val span = maxPotential - blendPotential
            return if (span > 1e-12) targetPower * ((maxPotential - potential) / span) else 0.0
        }

        return -(potential - maxPotential)
    }

    private fun syncSourceCurrents(portPotentials: DoubleArray, sourceCurrents: DoubleArray) {
        for (j in 0 until sourceCount) {
            val source = sources[j]
            val targetPower = source.targetPower * powerScale

            if (targetPower < 1e-12) {
                sourceCurrents[j] = 0.0
            }
            else {
                val potential = sourceSign[j] * portPotentials[sourcePort[j]]
                val effectivePower = sourceEffectivePower(source, potential)
                val safePotential = if (potential >= 0.0) max(potential, 1e-6) else min(potential, -1e-6)
                sourceCurrents[j] = effectivePower / safePotential
            }
        }
    }

    private fun evaluate(portPotentials: DoubleArray, sourceCurrents: DoubleArray, fillLinearization: Boolean) {
        val uCount = portCount
        Arrays.fill(iNet, 0.0)

        if (fillLinearization) {
            Arrays.fill(cNet, 0.0)
            Arrays.fill(gNet, 0.0)
        }

        var maxRel = 0.0
        var meritSum = 0.0
        var maxSrcPErr = 0.0

        for (i in 0 until consumerCount) {
            val consumer = consumers[i]
            val u = consumerPort[i]
            val sign = consumerSign[i]
            val potential = sign * portPotentials[u]
            iNet[u] -= sign * consumerCurrent(consumer, potential)

            if (fillLinearization) {
                gNet[u] -= consumerSlope(consumer, potential)
            }
        }

        for (j in 0 until sourceCount) {
            val source = sources[j]
            val u = sourcePort[j]
            val sign = sourceSign[j]
            val potential = sign * portPotentials[u]
            val currentOut = sourceCurrents[j]
            iNet[u] += sign * currentOut

            val targetPower = source.targetPower * powerScale
            val residualS: Double
            val scaleS: Double
            val alpha: Double
            val beta: Double

            if (targetPower < 1e-12) {
                residualS = currentOut
                scaleS = 1.0
                alpha = 0.0
                beta = 1.0
            }
            else {
                val maxPotential = source.maxPotential
                val blendPotential = maxPotential * source.blendRegion
                val effectivePower: Double
                val dPowerDPotential: Double

                if (potential <= blendPotential) {
                    effectivePower = targetPower
                    dPowerDPotential = 0.0
                }
                else if (potential <= maxPotential) {
                    val span = maxPotential - blendPotential

                    if (span > 1e-12) {
                        effectivePower = targetPower * ((maxPotential - potential) / span)
                        dPowerDPotential = -targetPower / span
                    }
                    else {
                        effectivePower = 0.0
                        dPowerDPotential = 0.0
                    }
                }
                else {
                    effectivePower = -(potential - maxPotential)
                    dPowerDPotential = -1.0
                }

                residualS = potential * currentOut - effectivePower
                scaleS = max(1.0, max(targetPower, maxPotential))
                alpha = currentOut - dPowerDPotential
                beta = potential

                val powerError = abs(residualS)

                if (powerError > maxSrcPErr) {
                    maxSrcPErr = powerError
                }
            }

            val rel = abs(residualS) / scaleS

            if (rel > maxRel) {
                maxRel = rel
            }

            meritSum += rel * rel

            if (fillLinearization) {
                val safeBeta = if (abs(beta) < 1e-12) (if (beta >= 0.0) 1e-12 else -1e-12) else beta
                val cs = -residualS / safeBeta
                val gs = -alpha / safeBeta
                cSrc[j] = cs
                gSrc[j] = gs
                cNet[u] += sign * cs
                gNet[u] += gs
            }
        }

        for (k in 0 until uCount) {
            iEff[k] = iNet[k] + portGN[k] * portPotentials[k]
        }

        val zArr = zMat

        for (u in 0 until uCount) {
            val rowOff = u * uCount
            var acc = portPotentials[u] - v0[u]

            for (k in 0 until uCount) {
                acc -= zArr[rowOff + k] * iEff[k]
            }

            rV[u] = acc
            val rel = abs(acc) / rVScale[u]

            if (rel > maxRel) {
                maxRel = rel
            }

            meritSum += rel * rel
        }

        evalMaxRel = maxRel
        evalMerit = 0.5 * meritSum
        evalMaxSrcPErr = maxSrcPErr
    }

    private fun isEvalConverged(srcPowerTol: Double): Boolean {
        return evalMaxRel < 1e-9 && evalMaxSrcPErr <= srcPowerTol
    }

    private fun hasAvoidableReversal(portPotentials: DoubleArray): Boolean {
        for (j in 0 until sourceCount) {
            val u = sourcePort[j]

            if (sources[j].targetPower >= 1e-12 && sourceSign[j] * portPotentials[u] < 0.0 && activePortSign(u) != 0.0) {
                return true
            }
        }

        return false
    }

    private fun isRunaway(portPotentials: DoubleArray): Boolean {
        var limit = 1.0

        for (j in 0 until sourceCount) {
            limit += sources[j].maxPotential
        }

        limit *= RUNAWAY_FACTOR
        var isSuspicious = false

        for (u in 0 until portCount) {
            if (abs(portPotentials[u]) > limit && activePortSign(u) != 0.0) {
                isSuspicious = true
            }
        }

        if (!isSuspicious) {
            return false
        }

        for (r in 0 until portCount) {
            val rowOffset = r * portCount

            for (k in 0 until portCount) {
                jacU[rowOffset + k] = (if (r == k) 1.0 else 0.0) - zMat[rowOffset + k] * portGN[k]
            }

            rhsU[r] = v0[r]
        }

        if (!denseLu.solve(jacU, rhsU, dvStep)) {
            return true
        }

        var largestExternal = 0.0

        for (u in 0 until portCount) {
            largestExternal = max(largestExternal, abs(dvStep[u]))
        }

        limit += RUNAWAY_FACTOR * largestExternal

        for (u in 0 until portCount) {
            if (abs(portPotentials[u]) > limit && activePortSign(u) != 0.0) {
                return true
            }
        }

        return false
    }

    private fun activePortSign(u: Int): Double {
        if (abs(zMat[u * portCount + u]) < 1e-14) {
            return 0.0
        }

        var result = 0.0
        val portSourceIndices = portSources[u]

        for (index in portSourceIndices.indices) {
            val j = portSourceIndices[index]

            if (sources[j].targetPower >= 1e-12) {
                if (result != 0.0 && result != sourceSign[j]) {
                    return 0.0
                }

                result = sourceSign[j]
            }
        }

        return result
    }

    private fun finishPass(): Boolean {
        if (!passConverged) {
            recordBest()
            return false
        }

        if (isRunaway(vCur)) {
            passConverged = false
            return false
        }

        if (!hasAvoidableReversal(vCur)) {
            recordBest()
            return true
        }

        if (!hasReversedCandidate) {
            hasReversedCandidate = true
            vCur.copyInto(vReversed, 0, 0, portCount)
            iSrcCur.copyInto(iSrcReversed, 0, 0, sourceCount)
        }

        passConverged = false
        return false
    }

    private fun recordBest() {
        if (evalMerit < bestMerit) {
            bestMerit = evalMerit
            bestMaxRel = evalMaxRel
            bestMaxSrcPErr = evalMaxSrcPErr
            vCur.copyInto(vBest, 0, 0, portCount)
            iSrcCur.copyInto(iSrcBest, 0, 0, sourceCount)
        }
    }

    private fun runDampedNewtonPass(
        maxIters: Int,
        srcPowerTol: Double,
        allowNegativeCrossing: Boolean
    ) {
        val uCount = portCount
        var iters = 0
        var stallCount = 0
        Arrays.fill(meritWindow, 0.0)
        var winCount = 0

        while (iters < maxIters) {
            evaluate(vCur, iSrcCur, true)

            if (isEvalConverged(srcPowerTol)) {
                passConverged = true
                passIters = iters
                return
            }

            val curMerit = evalMerit
            meritWindow[winCount % meritWindow.size] = curMerit
            winCount++
            var meritRef = curMerit
            val winLimit = min(winCount, meritWindow.size)

            for (w in 0 until winLimit) {
                if (meritWindow[w] > meritRef) {
                    meritRef = meritWindow[w]
                }
            }

            iters++

            for (k in 0 until uCount) {
                gTotal[k] = portGN[k] + gNet[k]
            }

            val zArr = zMat

            for (u in 0 until uCount) {
                val rowOff = u * uCount
                var rhsVal = -rV[u]

                for (k in 0 until uCount) {
                    val zuk = zArr[rowOff + k]
                    jacU[rowOff + k] = (if (u == k) 1.0 else 0.0) - zuk * gTotal[k]
                    rhsVal += zuk * cNet[k]
                }

                rhsU[u] = rhsVal
            }

            if (!solveReducedNewtonStep()) {
                passConverged = false
                passIters = iters
                return
            }

            for (j in 0 until sourceCount) {
                diSrcStep[j] = cSrc[j] + gSrc[j] * sourceSign[j] * dvStep[sourcePort[j]]
            }

            var alphaMax = 1.0

            if (!allowNegativeCrossing) {
                for (u in 0 until uCount) {
                    if (abs(zMat[u * uCount + u]) < 1e-14) {
                        continue
                    }

                    val sList = portSources[u]
                    var activeSign = 0.0

                    for (idx in sList.indices) {
                        val si = sList[idx]

                        if (sources[si].targetPower >= 1e-12) {
                            activeSign = sourceSign[si]
                            break
                        }
                    }

                    if (activeSign != 0.0) {
                        val vSigned = activeSign * vCur[u]
                        val dvSigned = activeSign * dvStep[u]

                        if (vSigned > 0.0 && dvSigned < 0.0) {
                            if (vSigned + alphaMax * dvSigned < 0.2 * vSigned) {
                                val cap = 0.8 * vSigned / (-dvSigned)

                                if (cap < alphaMax) {
                                    alphaMax = cap
                                }
                            }
                        }
                    }

                    val cList = portConsumers[u]

                    for (idx in cList.indices) {
                        val ci = cList[idx]
                        val consumer = consumers[ci]

                        if (consumer.targetPower >= 1e-12) {
                            val vAbs = abs(vCur[u])

                            if (vAbs * vAbs > consumer.targetPower * consumer.minEquivalentResistance) {
                                val vSign = if (vCur[u] >= 0.0) 1.0 else -1.0
                                val dvSigned = vSign * dvStep[u]

                                if (dvSigned < 0.0 && vAbs + alphaMax * dvSigned < 0.25 * vAbs) {
                                    val cap = 0.75 * vAbs / (-dvSigned)

                                    if (cap < alphaMax) {
                                        alphaMax = cap
                                    }
                                }
                            }
                        }
                    }
                }
            }

            var alpha = alphaMax
            var accepted = false
            lsBestMerit = curMerit
            lsBestAlpha = 0.0
            lsBestUsedProj = false

            for (ls in 0 until 3) {
                for (u in 0 until uCount) {
                    vTry[u] = vCur[u] + alpha * dvStep[u]
                }

                for (j in 0 until sourceCount) {
                    iSrcTry[j] = iSrcCur[j] + alpha * diSrcStep[j]
                }

                evaluate(vTry, iSrcTry, false)

                if (evalMerit < lsBestMerit) {
                    lsBestMerit = evalMerit
                    lsBestAlpha = alpha
                    lsBestUsedProj = false
                }

                if (evalMerit <= (1.0 - 1e-4 * alpha) * meritRef) {
                    vTry.copyInto(vCur, 0, 0, uCount)
                    iSrcTry.copyInto(iSrcCur, 0, 0, sourceCount)
                    accepted = true
                    break
                }

                alpha *= 0.5
            }

            if (!accepted) {
                accepted = runProjectedAndSlowLineSearch(alphaMax, alpha, curMerit, meritRef)
            }

            if (accepted) {
                if (lsBestMerit >= 0.995 * curMerit && curMerit > 1e-16) {
                    stallCount++

                    if (stallCount >= 5) {
                        break
                    }
                }
                else {
                    stallCount = 0
                }
            }
            else if (lsBestAlpha > 0.0) {
                for (u in 0 until uCount) {
                    vCur[u] += lsBestAlpha * dvStep[u]
                }

                if (lsBestUsedProj) {
                    syncSourceCurrents(vCur, iSrcCur)
                }
                else {
                    for (j in 0 until sourceCount) {
                        iSrcCur[j] += lsBestAlpha * diSrcStep[j]
                    }
                }

                stallCount++

                if (stallCount >= 3) {
                    break
                }
            }
            else {
                var nudged = false

                for (i in 0 until consumerCount) {
                    val u = consumerPort[i]
                    val sign = consumerSign[i]
                    val vSigned = sign * vCur[u]
                    val dvSigned = sign * dvStep[u]

                    if (consumers[i].targetPower > 0.0 && vSigned <= 0.0 && dvSigned > 0.0) {
                        vCur[u] = sign * 1e-9
                        nudged = true
                    }
                }

                if (nudged && stallCount < 3) {
                    stallCount++
                    continue
                }

                break
            }
        }

        evaluate(vCur, iSrcCur, false)
        passConverged = isEvalConverged(srcPowerTol)
        passIters = iters
    }

    private fun runProjectedAndSlowLineSearch(
        alphaMax: Double,
        startAlpha: Double,
        curMerit: Double,
        meritRef: Double
    ): Boolean {
        val uCount = portCount

        if (sourceCount > 0) {
            var projAlpha = alphaMax

            for (ls in 0 until 4) {
                for (u in 0 until uCount) {
                    vTry[u] = vCur[u] + projAlpha * dvStep[u]
                }

                var canProject = true

                for (j in 0 until sourceCount) {
                    val source = sources[j]

                    if (source.targetPower * powerScale >= 1e-12) {
                        val vSigned = sourceSign[j] * vTry[sourcePort[j]]

                        if (vSigned <= 1e-3 * max(1.0, source.maxPotential)) {
                            canProject = false
                            break
                        }
                    }
                }

                if (canProject) {
                    syncSourceCurrents(vTry, iSrcProj)
                    evaluate(vTry, iSrcProj, false)

                    if (evalMerit < lsBestMerit) {
                        lsBestMerit = evalMerit
                        lsBestAlpha = projAlpha
                        lsBestUsedProj = true
                    }

                    if (evalMerit <= (1.0 - 1e-4 * projAlpha) * curMerit) {
                        vTry.copyInto(vCur, 0, 0, uCount)
                        iSrcProj.copyInto(iSrcCur, 0, 0, sourceCount)
                        return true
                    }
                }

                projAlpha *= 0.5
            }
        }

        var alpha = startAlpha

        for (ls in 3 until 12) {
            for (u in 0 until uCount) {
                vTry[u] = vCur[u] + alpha * dvStep[u]
            }

            for (j in 0 until sourceCount) {
                iSrcTry[j] = iSrcCur[j] + alpha * diSrcStep[j]
            }

            evaluate(vTry, iSrcTry, false)

            if (evalMerit < lsBestMerit) {
                lsBestMerit = evalMerit
                lsBestAlpha = alpha
                lsBestUsedProj = false
            }

            if (evalMerit <= (1.0 - 1e-4 * alpha) * meritRef) {
                vTry.copyInto(vCur, 0, 0, uCount)
                iSrcTry.copyInto(iSrcCur, 0, 0, sourceCount)
                return true
            }

            alpha *= 0.5
        }

        return false
    }

    private fun runLevenbergMarquardtPass(
        maxIters: Int,
        srcPowerTol: Double,
        preservePositiveSources: Boolean
    ) {
        val uCount = portCount
        val dim = lmDim
        val lmSolver = ensureLmWorkspace()
        var lambda = 1e-3
        var iters = 0
        evaluate(vCur, iSrcCur, false)

        if (isEvalConverged(srcPowerTol)) {
            passConverged = true
            passIters = 0
            return
        }

        while (iters < maxIters) {
            evaluate(vCur, iSrcCur, false)

            if (isEvalConverged(srcPowerTol)) {
                passConverged = true
                passIters = iters
                return
            }

            val curMerit = evalMerit
            iters++
            Arrays.fill(lmJac, 0.0)
            Arrays.fill(gNet, 0.0)

            for (i in 0 until consumerCount) {
                val consumer = consumers[i]
                val u = consumerPort[i]
                val potential = consumerSign[i] * vCur[u]
                gNet[u] -= consumerSlope(consumer, potential)
            }

            for (k in 0 until uCount) {
                gTotal[k] = portGN[k] + gNet[k]
            }

            for (u in 0 until uCount) {
                val invScale = 1.0 / rVScale[u]
                lmRes[u] = rV[u] * invScale
                val rowOff = u * dim
                val zRow = u * uCount

                for (k in 0 until uCount) {
                    val delta = if (u == k) 1.0 else 0.0
                    lmJac[rowOff + k] = (delta - zMat[zRow + k] * gTotal[k]) * invScale
                }

                for (j in 0 until sourceCount) {
                    val su = sourcePort[j]
                    lmJac[rowOff + uCount + j] = (-zMat[zRow + su] * sourceSign[j]) * invScale
                }
            }

            for (j in 0 until sourceCount) {
                val source = sources[j]
                val u = sourcePort[j]
                val sign = sourceSign[j]
                val potential = sign * vCur[u]
                val currentOut = iSrcCur[j]
                val targetPower = source.targetPower * powerScale
                val row = uCount + j
                val rowOff = row * dim

                if (targetPower < 1e-12) {
                    lmRes[row] = currentOut
                    lmJac[rowOff + uCount + j] = 1.0
                }
                else {
                    val maxPotential = source.maxPotential
                    val blendPotential = maxPotential * source.blendRegion
                    val effectivePower: Double
                    val dPowerDPotential: Double

                    if (potential <= blendPotential) {
                        effectivePower = targetPower
                        dPowerDPotential = 0.0
                    }
                    else if (potential <= maxPotential) {
                        val span = maxPotential - blendPotential

                        if (span > 1e-12) {
                            effectivePower = targetPower * ((maxPotential - potential) / span)
                            dPowerDPotential = -targetPower / span
                        }
                        else {
                            effectivePower = 0.0
                            dPowerDPotential = 0.0
                        }
                    }
                    else {
                        effectivePower = -(potential - maxPotential)
                        dPowerDPotential = -1.0
                    }

                    val invScale = 1.0 / max(1.0, max(targetPower, maxPotential))
                    lmRes[row] = (potential * currentOut - effectivePower) * invScale
                    lmJac[rowOff + u] = ((currentOut - dPowerDPotential) * sign) * invScale
                    lmJac[rowOff + uCount + j] = potential * invScale
                }
            }

            var accepted = false

            for (attempt in 0 until 8) {
                for (r in 0 until dim) {
                    var rhsAcc = 0.0

                    for (k in 0 until dim) {
                        rhsAcc -= lmJac[k * dim + r] * lmRes[k]
                    }

                    lmRhs[r] = rhsAcc

                    for (c in r until dim) {
                        var sum = 0.0

                        for (k in 0 until dim) {
                            sum += lmJac[k * dim + r] * lmJac[k * dim + c]
                        }

                        lmNormal[r * dim + c] = sum
                        lmNormal[c * dim + r] = sum
                    }
                }

                for (r in 0 until dim) {
                    val diagVal = lmNormal[r * dim + r]
                    lmNormal[r * dim + r] = diagVal + lambda * max(1e-12, diagVal)
                }

                if (!lmSolver.solve(lmNormal, lmRhs, lmStep)) {
                    lambda *= 10.0
                    continue
                }

                var stepScale = 1.0

                if (preservePositiveSources) {
                    for (u in 0 until uCount) {
                        if (abs(zMat[u * uCount + u]) < 1e-14) {
                            continue
                        }

                        val sList = portSources[u]

                        for (idx in sList.indices) {
                            val si = sList[idx]

                            if (sources[si].targetPower >= 1e-12) {
                                val sign = sourceSign[si]
                                val vSigned = sign * vCur[u]
                                val dvSigned = sign * lmStep[u]

                                if (vSigned > 0.0 && vSigned + stepScale * dvSigned < 0.2 * vSigned) {
                                    val cap = 0.8 * vSigned / (-dvSigned)

                                    if (cap < stepScale) {
                                        stepScale = cap
                                    }
                                }

                                break
                            }
                        }
                    }
                }

                for (u in 0 until uCount) {
                    vTry[u] = vCur[u] + stepScale * lmStep[u]
                }

                for (j in 0 until sourceCount) {
                    iSrcTry[j] = iSrcCur[j] + stepScale * lmStep[uCount + j]
                }

                evaluate(vTry, iSrcTry, false)

                if (evalMerit < curMerit) {
                    vTry.copyInto(vCur, 0, 0, uCount)
                    iSrcTry.copyInto(iSrcCur, 0, 0, sourceCount)
                    lambda = max(1e-9, lambda * 0.25)
                    accepted = true
                    break
                }

                lambda *= 5.0
            }

            if (!accepted) {
                break
            }
        }

        evaluate(vCur, iSrcCur, false)
        passConverged = isEvalConverged(srcPowerTol)
        passIters = iters
    }

    private fun initHighVoltageBranch() {
        val uCount = portCount
        Arrays.fill(initPinnedSrc, false)
        Arrays.fill(initVTarget, 0.0)
        var maxActiveSrcV = 0.0

        for (u in 0 until uCount) {
            if (abs(zMat[u * uCount + u]) < 1e-14) {
                continue
            }

            val sList = portSources[u]
            var activeSign = 0.0
            var activeVMax = 0.0
            var activeBlend = 0.95

            for (idx in sList.indices) {
                val si = sList[idx]
                val source = sources[si]

                if (source.targetPower >= 1e-12) {
                    activeSign = sourceSign[si]

                    if (source.maxPotential > activeVMax) {
                        activeVMax = source.maxPotential
                        activeBlend = source.blendRegion
                    }
                }
            }

            if (activeSign != 0.0) {
                initPinnedSrc[u] = true
                initVTarget[u] = activeSign * activeVMax * (0.5 * (1.0 + activeBlend))

                if (activeVMax > maxActiveSrcV) {
                    maxActiveSrcV = activeVMax
                }
            }
        }

        for (r in 0 until uCount) {
            val rowOff = r * uCount
            var rhsVal = v0[r]

            for (k in 0 until uCount) {
                val zrk = zMat[rowOff + k]
                val ark = (if (r == k) 1.0 else 0.0) - zrk * portGN[k]

                if (initPinnedSrc[k]) {
                    jacU[rowOff + k] = -zrk
                    rhsVal -= ark * initVTarget[k]
                }
                else {
                    jacU[rowOff + k] = ark
                }
            }

            rhsU[r] = rhsVal
        }

        val solved = uCount <= 256 && denseLu.solve(jacU, rhsU, dvStep)

        for (u in 0 until uCount) {
            if (initPinnedSrc[u]) {
                vCur[u] = initVTarget[u]
            }
            else if (abs(zMat[u * uCount + u]) < 1e-14) {
                vCur[u] = v0[u]
            }
            else if (solved && dvStep[u].isFinite() && abs(dvStep[u]) < 1e7) {
                vCur[u] = dvStep[u]
            }
            else if (maxActiveSrcV > 0.0 && portConsumers[u].isNotEmpty()) {
                val cSign = consumerSign[portConsumers[u][0]]
                vCur[u] = cSign * maxActiveSrcV * 0.9
            }
            else {
                vCur[u] = vInit[u]
            }
        }

        syncSourceCurrents(vCur, iSrcCur)
    }

    private fun initResistiveConsumerBranch() {
        val uCount = portCount
        Arrays.fill(initPinnedSrc, false)
        Arrays.fill(initVTarget, 0.0)

        for (u in 0 until uCount) {
            if (abs(zMat[u * uCount + u]) < 1e-14) {
                continue
            }

            val sList = portSources[u]
            var activeSign = 0.0
            var activeVMax = 0.0

            for (idx in sList.indices) {
                val si = sList[idx]
                val source = sources[si]

                if (source.targetPower >= 1e-12) {
                    activeSign = sourceSign[si]

                    if (source.maxPotential > activeVMax) {
                        activeVMax = source.maxPotential
                    }
                }
            }

            if (activeSign != 0.0) {
                initPinnedSrc[u] = true
                var targetMag = activeVMax * 0.25

                if (bestMerit < Double.MAX_VALUE) {
                    val bestSigned = activeSign * vBest[u]

                    if (bestSigned > 1.0 && bestSigned < targetMag) {
                        targetMag = bestSigned
                    }
                }

                initVTarget[u] = activeSign * targetMag
            }
        }

        for (k in 0 until uCount) {
            var gMinSum = 0.0
            val cList = portConsumers[k]

            for (idx in cList.indices) {
                val consumer = consumers[cList[idx]]

                if (consumer.targetPower > 0.0) {
                    gMinSum += 1.0 / max(1e-12, consumer.minEquivalentResistance)
                }
            }

            gTotal[k] = gMinSum
        }

        for (r in 0 until uCount) {
            val rowOff = r * uCount
            var rhsVal = v0[r]

            for (k in 0 until uCount) {
                val zrk = zMat[rowOff + k]
                val ark = (if (r == k) 1.0 else 0.0) - zrk * portGN[k]

                if (initPinnedSrc[k]) {
                    jacU[rowOff + k] = -zrk
                    rhsVal -= ark * initVTarget[k]
                }
                else {
                    jacU[rowOff + k] = ark + zrk * gTotal[k]
                }
            }

            rhsU[r] = rhsVal
        }

        val solved = uCount <= 256 && denseLu.solve(jacU, rhsU, dvStep)

        if (solved) {
            for (u in 0 until uCount) {
                if (initPinnedSrc[u]) {
                    vCur[u] = initVTarget[u]
                }
                else if (dvStep[u].isFinite()) {
                    vCur[u] = dvStep[u]
                }
                else {
                    vCur[u] = vInit[u]
                }
            }
        }
        else {
            for (r in 0 until uCount) {
                val rowOff = r * uCount

                for (k in 0 until uCount) {
                    val zrk = zMat[rowOff + k]
                    val ark = (if (r == k) 1.0 else 0.0) - zrk * portGN[k]
                    jacU[rowOff + k] = ark + zrk * gTotal[k]
                }

                rhsU[r] = v0[r]
            }

            val linearSolved = uCount <= 256 && denseLu.solve(jacU, rhsU, dvStep)

            for (u in 0 until uCount) {
                if (linearSolved && dvStep[u].isFinite()) {
                    vCur[u] = dvStep[u]
                }
                else {
                    vCur[u] = vInit[u]
                }
            }
        }

        syncSourceCurrents(vCur, iSrcCur)
    }

    private fun initLinearResistiveNoPin(keepBestSources: Boolean) {
        val uCount = portCount

        if (keepBestSources && bestMerit < Double.MAX_VALUE) {
            Arrays.fill(iNet, 0.0)

            for (j in 0 until sourceCount) {
                iNet[sourcePort[j]] += sourceSign[j] * iSrcBest[j]
            }
        }
        else {
            Arrays.fill(iNet, 0.0)
        }

        if (bestMerit < Double.MAX_VALUE) {
            vBest.copyInto(vCur, 0, 0, uCount)
        }
        else {
            vInit.copyInto(vCur, 0, 0, uCount)
        }

        for (pass in 0 until 3) {
            for (k in 0 until uCount) {
                var gMinSum = 0.0
                val cList = portConsumers[k]

                for (idx in cList.indices) {
                    val ci = cList[idx]
                    val consumer = consumers[ci]

                    if (consumer.targetPower > 0.0 && (pass == 0 || consumerSign[ci] * vCur[k] > 0.0)) {
                        if (pass == 0 && bestMerit < Double.MAX_VALUE && consumerSign[ci] * vCur[k] <= 0.0) {
                            continue
                        }

                        gMinSum += 1.0 / max(1e-12, consumer.minEquivalentResistance)
                    }
                }

                gTotal[k] = gMinSum
            }

            for (r in 0 until uCount) {
                val rowOff = r * uCount
                var rhsVal = v0[r]

                for (k in 0 until uCount) {
                    val zrk = zMat[rowOff + k]
                    val ark = (if (r == k) 1.0 else 0.0) - zrk * portGN[k]
                    jacU[rowOff + k] = ark + zrk * gTotal[k]
                    rhsVal += zrk * iNet[k]
                }

                rhsU[r] = rhsVal
            }

            val solved = uCount <= 256 && denseLu.solve(jacU, rhsU, dvStep)

            if (!solved) {
                break
            }

            for (u in 0 until uCount) {
                if (dvStep[u].isFinite()) {
                    vCur[u] = dvStep[u]
                }
            }
        }

        if (keepBestSources && bestMerit < Double.MAX_VALUE) {
            iSrcBest.copyInto(iSrcCur, 0, 0, sourceCount)
        }
        else {
            syncSourceCurrents(vCur, iSrcCur)
        }
    }

    private fun runForwardPass(srcPowerTol: Double): Int {
        val uCount = portCount

        if (uCount > 256) {
            return 0
        }

        var iters = 0

        for (attempt in 0 until FORWARD_ATTEMPTS) {
            val relaxation = 1.0 / (attempt % 2 + 1)

            if (attempt == 0) {
                initHighVoltageBranch()
            }
            else if (attempt == 2) {
                initResistiveConsumerBranch()
            }

            for (step in 0 until FORWARD_STEPS) {
                iters++
                assembleForwardSystem()

                if (!denseLu.solve(jacU, rhsU, dvStep)) {
                    passConverged = false
                    return iters
                }

                var largestChange = 0.0

                for (u in 0 until uCount) {
                    if (!dvStep[u].isFinite()) {
                        passConverged = false
                        return iters
                    }

                    val previous = vCur[u]
                    var next = previous + relaxation * (dvStep[u] - previous)
                    val direction = activePortSign(u)

                    if (direction != 0.0 && direction * next < 0.25 * direction * previous) {
                        next = 0.25 * previous
                    }

                    largestChange = max(largestChange, abs(next - previous) / max(1e-6, abs(next)))
                    vCur[u] = next
                }

                if (largestChange < 1e-6) {
                    break
                }
            }

            vCur.copyInto(vForward, 0, 0, uCount)
            syncSourceCurrents(vCur, iSrcCur)
            runDampedNewtonPass(24, srcPowerTol, allowNegativeCrossing = false)
            iters += passIters

            if (finishPass()) {
                return iters
            }

            vForward.copyInto(vCur, 0, 0, uCount)
        }

        return iters
    }

    private fun assembleForwardSystem() {
        val uCount = portCount
        Arrays.fill(gTotal, 0.0)
        Arrays.fill(iNet, 0.0)

        for (i in 0 until consumerCount) {
            val potential = consumerSign[i] * vCur[consumerPort[i]]

            if (potential > 0.0) {
                gTotal[consumerPort[i]] += consumerCurrent(consumers[i], potential) / potential
            }
        }

        for (j in 0 until sourceCount) {
            val source = sources[j]
            val potential = sourceSign[j] * vCur[sourcePort[j]]

            if (source.targetPower < 1e-12 || abs(potential) < 1e-12) {
                continue
            }

            val current = sourceEffectivePower(source, potential) / potential
            val blendPotential = source.maxPotential * source.blendRegion
            val span = source.maxPotential - blendPotential
            var conductance = current / potential

            if (potential > source.maxPotential) {
                conductance = source.maxPotential / (potential * potential)
            }
            else if (potential > blendPotential && span > 1e-12) {
                conductance += source.targetPower / (span * potential)
            }

            gTotal[sourcePort[j]] += conductance
            iNet[sourcePort[j]] += sourceSign[j] * (current + conductance * potential)
        }

        for (r in 0 until uCount) {
            val rowOffset = r * uCount
            var known = v0[r]

            for (k in 0 until uCount) {
                val impedance = zMat[rowOffset + k]
                jacU[rowOffset + k] = (if (r == k) 1.0 else 0.0) + impedance * (gTotal[k] - portGN[k])
                known += impedance * iNet[k]
            }

            rhsU[r] = known
        }
    }

    private fun runPositiveConductanceSecantPass(maxIters: Int, srcPowerTol: Double): Int {
        val uCount = portCount

        if (uCount > 256) {
            return 0
        }

        var anyActiveSource = false

        for (j in 0 until sourceCount) {
            if (sources[j].targetPower * powerScale >= 1e-12) {
                anyActiveSource = true
                break
            }
        }

        initLinearResistiveNoPin(keepBestSources = anyActiveSource)
        val relax = if (anyActiveSource) 0.5 else 0.75
        var iters = 0

        while (iters < maxIters) {
            evaluate(vCur, iSrcCur, false)

            if (isEvalConverged(srcPowerTol)) {
                passConverged = true
                return iters
            }

            iters++
            Arrays.fill(gTotal, 0.0)

            for (i in 0 until consumerCount) {
                val consumer = consumers[i]
                val targetPower = consumer.targetPower * powerScale

                if (targetPower <= 0.0) {
                    continue
                }

                val u = consumerPort[i]
                val potential = consumerSign[i] * vCur[u]

                if (potential > 0.0) {
                    val minR = max(1e-12, consumer.minEquivalentResistance)
                    val gSec = if (potential * potential <= targetPower * minR) {
                        1.0 / minR
                    }
                    else {
                        targetPower / (potential * potential)
                    }
                    gTotal[u] += gSec
                }
            }

            Arrays.fill(iNet, 0.0)

            for (j in 0 until sourceCount) {
                val source = sources[j]
                val targetPower = source.targetPower * powerScale

                if (targetPower < 1e-12) {
                    iSrcCur[j] = 0.0
                }
                else {
                    val u = sourcePort[j]
                    val sign = sourceSign[j]
                    val potential = sign * vCur[u]
                    val safeV = if (potential >= 0.0) max(potential, 1e-3) else min(potential, -1e-3)
                    val effP = sourceEffectivePower(source, potential)
                    val iOut = effP / safeV
                    iSrcCur[j] = iOut

                    val maxPotential = source.maxPotential
                    val blendPotential = maxPotential * source.blendRegion
                    var gDroop = 0.0

                    if (potential > blendPotential && potential <= maxPotential) {
                        val span = maxPotential - blendPotential

                        if (span > 1e-12) {
                            gDroop = (targetPower / span + effP / safeV) / safeV
                        }
                    }
                    else if (potential > maxPotential) {
                        gDroop = maxPotential / (safeV * safeV)
                    }

                    if (gDroop > 0.0) {
                        gTotal[u] += gDroop
                        iNet[u] += sign * (iOut + gDroop * potential)
                    }
                    else {
                        iNet[u] += sign * iOut
                    }
                }
            }

            for (r in 0 until uCount) {
                val rowOff = r * uCount
                var rhsVal = v0[r]

                for (k in 0 until uCount) {
                    val zrk = zMat[rowOff + k]
                    val ark = (if (r == k) 1.0 else 0.0) - zrk * portGN[k]
                    jacU[rowOff + k] = ark + zrk * gTotal[k]
                    rhsVal += zrk * iNet[k]
                }

                rhsU[r] = rhsVal
            }

            if (!denseLu.solve(jacU, rhsU, dvStep)) {
                break
            }

            var maxDelta = 0.0

            for (u in 0 until uCount) {
                val nextV = dvStep[u]

                if (!nextV.isFinite()) {
                    return iters
                }

                val dampedV = (1.0 - relax) * vCur[u] + relax * nextV
                val diff = abs(dampedV - vCur[u])

                if (diff > maxDelta) {
                    maxDelta = diff
                }

                vCur[u] = dampedV
            }

            syncSourceCurrents(vCur, iSrcCur)

            if (maxDelta < 1e-10) {
                break
            }
        }

        evaluate(vCur, iSrcCur, false)
        passConverged = isEvalConverged(srcPowerTol)
        return iters
    }

    fun solve(): Int {
        val uCount = portCount

        if (uCount == 0) {
            lastNewtonIterations = 0
            lastMaxPowerResidual = 0.0
            return 0
        }

        if (hasPrevSolution) {
            vCur.copyInto(vBest, 0, 0, uCount)
            iSrcCur.copyInto(iSrcBest, 0, 0, sourceCount)
        }

        ensurePortMatrixCache()

        val nodeV = simulation.system.spdSolver.nodePotentials

        for (u in 0 until uCount) {
            val p = portNodeP[u]
            val n = portNodeN[u]
            vInit[u] = (if (p >= 0) nodeV[p] else 0.0) - (if (n >= 0) nodeV[n] else 0.0)
            iNInit[u] = 0.0
        }

        for (i in 0 until consumerCount) {
            val consumer = consumers[i]
            val u = consumerPort[i]
            iNInit[u] += consumerSign[i] * consumer.nortonCurrent
        }

        for (j in 0 until sourceCount) {
            val source = sources[j]
            val u = sourcePort[j]
            val sign = sourceSign[j]
            iNInit[u] += sign * source.nortonCurrent
            iSrcCur[j] = source.nortonCurrent - (sign * vInit[u]) * source.nortonConductance
        }

        for (u in 0 until uCount) {
            val rowOff = u * uCount
            var acc = vInit[u]

            for (k in 0 until uCount) {
                acc -= zMat[rowOff + k] * iNInit[k]
            }

            v0[u] = acc
        }

        var circuitVRef = 1.0
        var circuitIScale = 1e-6

        for (j in 0 until sourceCount) {
            val s = sources[j]

            if (s.maxPotential > circuitVRef) {
                circuitVRef = s.maxPotential
            }

            if (s.targetPower > 0.0) {
                val estI = s.targetPower / max(1.0, s.maxPotential)

                if (estI > circuitIScale) {
                    circuitIScale = estI
                }
            }
        }

        for (i in 0 until consumerCount) {
            val c = consumers[i]

            if (c.targetPower > 0.0) {
                val estI = c.targetPower / circuitVRef

                if (estI > circuitIScale) {
                    circuitIScale = estI
                }
            }
        }

        for (u in 0 until uCount) {
            var scale = max(1.0, max(abs(v0[u]), abs(vInit[u])))
            val sList = portSources[u]
            var hasActiveSource = false

            for (idx in sList.indices) {
                val source = sources[sList[idx]]

                if (source.maxPotential > scale) {
                    scale = source.maxPotential
                }

                if (source.targetPower >= 1e-12) {
                    hasActiveSource = true
                }
            }

            rVScale[u] = max(aRowMax[u] * scale, zRowMax[u] * circuitIScale)

            if (hasActiveSource && abs(zMat[u * uCount + u]) < 1e-14 && abs(v0[u]) < 1e-12) {
                throw ElectricalSimulation.PowerSourceSolverException(
                    simulation,
                    ElectricalSimulation.PowerSourceSolverFailurePoint.CouldNotDetermineStep
                )
            }
        }

        val srcPowerTol = max(simulation.powerSourceResidualTolerance, 1e-7 * maxSourcePower())

        vInit.copyInto(vCur, 0, 0, uCount)
        evaluate(vCur, iSrcCur, false)

        if (isEvalConverged(srcPowerTol) && !hasAvoidableReversal(vCur) && !isRunaway(vCur)) {
            var consumersMatched = true

            for (i in 0 until consumerCount) {
                val consumer = consumers[i]
                val potential = consumerSign[i] * vCur[consumerPort[i]]
                val currentExact = consumerCurrent(consumer, potential)
                val currentLinear = (potential * consumer.nortonConductance) - consumer.nortonCurrent
                val scale = max(1.0, max(abs(currentExact), abs(currentLinear)))

                if (abs(currentExact - currentLinear) > 1e-8 * scale) {
                    consumersMatched = false
                    break
                }
            }

            if (consumersMatched) {
                hasPrevSolution = true
                lastNewtonIterations = 0
                lastMaxPowerResidual = evalMaxSrcPErr
                return 0
            }
        }

        val initMerit = evalMerit
        var isColdStart = false
        var initOverMax = false

        for (u in 0 until uCount) {
            val sList = portSources[u]

            for (idx in sList.indices) {
                val si = sList[idx]
                val source = sources[si]

                if (source.targetPower >= 1e-12) {
                    val vSigned = sourceSign[si] * vCur[u]

                    if (vSigned <= 1e-3) {
                        isColdStart = true
                    }
                    else if (vSigned > source.maxPotential) {
                        initOverMax = true
                    }

                    break
                }
            }
        }

        if (isColdStart) {
            initHighVoltageBranch()
        }
        else {
            for (j in 0 until sourceCount) {
                if (sources[j].targetPower < 1e-12) {
                    iSrcCur[j] = 0.0
                }
            }

            if (hasPrevSolution && !hasAvoidableReversal(vBest) && !isRunaway(vBest)) {
                var prevInBounds = true

                for (j in 0 until sourceCount) {
                    val source = sources[j]

                    if (source.targetPower < 1e-12) {
                        iSrcBest[j] = 0.0
                    }
                    else {
                        val vPrevSigned = sourceSign[j] * vBest[sourcePort[j]]

                        if (vPrevSigned <= 1e-3 || vPrevSigned > source.maxPotential) {
                            prevInBounds = false
                        }
                    }
                }

                evaluate(vBest, iSrcBest, false)

                if (evalMerit < initMerit || (initOverMax && prevInBounds)) {
                    vBest.copyInto(vCur, 0, 0, uCount)
                    iSrcBest.copyInto(iSrcCur, 0, 0, sourceCount)
                }
            }
        }

        var totalIters = 0
        bestMerit = Double.MAX_VALUE
        bestMaxRel = Double.MAX_VALUE
        bestMaxSrcPErr = Double.MAX_VALUE
        hasReversedCandidate = false

        runDampedNewtonPass(22, srcPowerTol, allowNegativeCrossing = false)
        totalIters += passIters

        if (!finishPass()) {
            totalIters += runFallbackStages(srcPowerTol, isColdStart)

            if (!passConverged && hasReversedCandidate) {
                vReversed.copyInto(vCur, 0, 0, uCount)
                iSrcReversed.copyInto(iSrcCur, 0, 0, sourceCount)
                evaluate(vCur, iSrcCur, false)
                passConverged = true
            }
        }

        val finalConverged: Boolean
        val finalMaxRel: Double
        val finalMaxSrcP: Double

        if (!passConverged) {
            vBest.copyInto(vCur, 0, 0, uCount)
            iSrcBest.copyInto(iSrcCur, 0, 0, sourceCount)
            finalConverged = bestMaxRel < 1e-9 && bestMaxSrcPErr <= srcPowerTol
            finalMaxRel = bestMaxRel
            finalMaxSrcP = bestMaxSrcPErr
        }
        else {
            finalConverged = true
            finalMaxRel = evalMaxRel
            finalMaxSrcP = evalMaxSrcPErr
        }

        for (j in 0 until sourceCount) {
            val source = sources[j]

            if (source.targetPower >= 1e-12) {
                val potential = sourceSign[j] * vCur[sourcePort[j]]

                if (abs(potential) < 1e-9 || !potential.isFinite() || !iSrcCur[j].isFinite()) {
                    throw ElectricalSimulation.PowerSourceSolverException(
                        simulation,
                        ElectricalSimulation.PowerSourceSolverFailurePoint.CouldNotDetermineStep
                    )
                }
            }
        }

        for (i in 0 until consumerCount) {
            val consumer = consumers[i]
            val potential = consumerSign[i] * vCur[consumerPort[i]]
            val currentIn = consumerCurrent(consumer, potential)
            consumer.nortonCurrent = (potential * consumer.nortonConductance) - currentIn
        }

        for (j in 0 until sourceCount) {
            val source = sources[j]
            val potential = sourceSign[j] * vCur[sourcePort[j]]
            source.nortonCurrent = (potential * source.nortonConductance) + iSrcCur[j]
        }

        simulation.solveFromPortSolver()

        hasPrevSolution = finalConverged
        lastNewtonIterations = totalIters
        lastMaxPowerResidual = finalMaxSrcP

        if (!finalConverged && sourceCount > 0 && finalMaxRel > 1e-4) {
            throw ElectricalSimulation.PowerSourceSolverException(
                simulation,
                ElectricalSimulation.PowerSourceSolverFailurePoint.DidNotConverge,
                "DidNotConverge iters=$totalIters maxRel=${"%.3e".format(finalMaxRel)} maxSrcP=${"%.3e".format(finalMaxSrcP)} v=${vCur.joinToString(",") { "%.2f".format(it) }}"
            )
        }

        return totalIters
    }

    private fun runFallbackStages(srcPowerTol: Double, alreadyTriedHighV: Boolean): Int {
        val uCount = portCount
        var extraIters = 0

        if (!alreadyTriedHighV) {
            initHighVoltageBranch()
            runDampedNewtonPass(24, srcPowerTol, allowNegativeCrossing = false)
            extraIters += passIters

            if (finishPass()) {
                return extraIters
            }
        }

        initResistiveConsumerBranch()
        runDampedNewtonPass(24, srcPowerTol, allowNegativeCrossing = false)
        extraIters += passIters

        if (finishPass()) {
            return extraIters
        }

        extraIters += runForwardPass(srcPowerTol)

        if (passConverged) {
            return extraIters
        }

        initLinearResistiveNoPin(keepBestSources = true)
        runDampedNewtonPass(24, srcPowerTol, allowNegativeCrossing = true)
        extraIters += passIters

        if (finishPass()) {
            return extraIters
        }

        initLinearResistiveNoPin(keepBestSources = false)
        runDampedNewtonPass(24, srcPowerTol, allowNegativeCrossing = true)
        extraIters += passIters

        if (finishPass()) {
            return extraIters
        }

        extraIters += runPositiveConductanceSecantPass(40, srcPowerTol)

        if (!finishPass()) {
            runDampedNewtonPass(20, srcPowerTol, allowNegativeCrossing = true)
            extraIters += passIters

            if (finishPass()) {
                return extraIters
            }
        }
        else {
            return extraIters
        }

        vBest.copyInto(vCur, 0, 0, uCount)
        iSrcBest.copyInto(iSrcCur, 0, 0, sourceCount)
        runLevenbergMarquardtPass(30, srcPowerTol, preservePositiveSources = true)
        extraIters += passIters

        if (finishPass()) {
            return extraIters
        }

        runDampedNewtonPass(15, srcPowerTol, allowNegativeCrossing = false)
        extraIters += passIters

        if (finishPass()) {
            return extraIters
        }

        extraIters += runHomotopyContinuation(srcPowerTol)
        finishPass()
        return extraIters
    }

    private fun runAdaptiveHomotopyBranch(srcPowerTol: Double): Int {
        val uCount = portCount

        if (vHomSave.size < uCount) {
            vHomSave = DoubleArray(uCount)
        }

        if (iSrcHomSave.size < sourceCount) {
            iSrcHomSave = DoubleArray(sourceCount)
        }

        var totalH = 0
        var tau = 0.02
        powerScale = tau
        syncSourceCurrents(vCur, iSrcCur)
        val initTol = max(srcPowerTol, 1e-2)
        runDampedNewtonPass(16, initTol, allowNegativeCrossing = true)
        totalH += passIters

        if (!passConverged) {
            runLevenbergMarquardtPass(18, initTol, preservePositiveSources = false)
            totalH += passIters
        }

        var dTau = 0.18
        var steps = 0

        while (tau < 1.0 - 1e-12 && steps < 32) {
            steps++
            vCur.copyInto(vHomSave, 0, 0, uCount)
            iSrcCur.copyInto(iSrcHomSave, 0, 0, sourceCount)

            val tauNext = if (tau + dTau >= 0.995) 1.0 else tau + dTau
            powerScale = tauNext
            syncSourceCurrents(vCur, iSrcCur)
            val stepTol = if (tauNext == 1.0) srcPowerTol else max(srcPowerTol, 1e-2)
            runDampedNewtonPass(16, stepTol, allowNegativeCrossing = true)
            totalH += passIters

            if (!passConverged) {
                runLevenbergMarquardtPass(18, stepTol, preservePositiveSources = false)
                totalH += passIters

                if (!passConverged) {
                    runDampedNewtonPass(10, stepTol, allowNegativeCrossing = true)
                    totalH += passIters
                }
            }

            if (passConverged) {
                tau = tauNext

                if (passIters <= 6) {
                    dTau = min(0.35, dTau * 1.5)
                }
            }
            else if (dTau > 0.015) {
                vHomSave.copyInto(vCur, 0, 0, uCount)
                iSrcHomSave.copyInto(iSrcCur, 0, 0, sourceCount)
                dTau *= 0.5
            }
            else {
                tau = tauNext
            }
        }

        powerScale = 1.0
        evaluate(vCur, iSrcCur, false)

        if (!isEvalConverged(srcPowerTol)) {
            runDampedNewtonPass(20, srcPowerTol, allowNegativeCrossing = true)
            totalH += passIters

            if (!passConverged) {
                runLevenbergMarquardtPass(25, srcPowerTol, preservePositiveSources = false)
                totalH += passIters

                if (!passConverged) {
                    runDampedNewtonPass(15, srcPowerTol, allowNegativeCrossing = true)
                    totalH += passIters
                }
            }
        }

        recordBest()
        return totalH
    }

    private fun runHomotopyContinuation(srcPowerTol: Double): Int {
        var totalH = 0

        try {
            powerScale = 0.02
            initHighVoltageBranch()
            totalH += runAdaptiveHomotopyBranch(srcPowerTol)

            if (!isEvalConverged(srcPowerTol)) {
                powerScale = 0.02
                initResistiveConsumerBranch()
                totalH += runAdaptiveHomotopyBranch(srcPowerTol)
            }

            if (!isEvalConverged(srcPowerTol)) {
                powerScale = 0.02
                initLinearResistiveNoPin(keepBestSources = false)
                totalH += runAdaptiveHomotopyBranch(srcPowerTol)
            }

            passConverged = isEvalConverged(srcPowerTol)
        }
        finally {
            powerScale = 1.0
        }

        return totalH
    }

    private fun maxSourcePower(): Double {
        var maxPower = 1.0

        for (j in 0 until sourceCount) {
            if (sources[j].targetPower > maxPower) {
                maxPower = sources[j].targetPower
            }
        }

        return maxPower
    }

    private fun solveReducedNewtonStep(): Boolean {
        val uCount = portCount

        if (denseLu.solve(jacU, rhsU, dvStep)) {
            return true
        }

        var lambda = 1e-6

        for (attempt in 0 until 5) {
            for (u in 0 until uCount) {
                val diagIdx = u * uCount + u
                val scale = max(1e-12, abs(jacU[diagIdx]))
                jacU[diagIdx] += lambda * scale
            }

            if (denseLu.solve(jacU, rhsU, dvStep)) {
                return true
            }

            lambda *= 100.0
        }

        return false
    }
}
