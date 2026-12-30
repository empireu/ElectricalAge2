package org.ageseries.libage.sim.electrical

import java.util.Arrays
import kotlin.math.abs

internal class MnaSpdSolver(
    private val nodeCount: Int,
    private val potentialSourceCount: Int,
    private val spiceLeakageConductance: Double,
    private val denseThreshold: Int = 6,
    private val enablePartialRefactor: Boolean = false
) {
    private val vsNodeP = IntArray(potentialSourceCount) { -1 }
    private val vsNodeN = IntArray(potentialSourceCount) { -1 }
    private val vsPotentials = DoubleArray(potentialSourceCount)
    val vsCurrents = DoubleArray(potentialSourceCount)

    private var edgeCount = 0
    private var edgeCap = 64
    private var edgeNodeP = IntArray(edgeCap)
    private var edgeNodeN = IntArray(edgeCap)
    private var edgeCond = DoubleArray(edgeCap)

    val knownNodeCurrents = DoubleArray(nodeCount)
    val nodePotentials = DoubleArray(nodeCount)

    var isSingularTopology = false
        private set

    private var reducedCount = 0
    private val nodeSuper = IntArray(nodeCount) { -1 }
    private val isVsNode = BooleanArray(nodeCount)
    private var vsTreeBfsNodes = IntArray(0)
    private val vsParentNode = IntArray(nodeCount) { -1 }
    private val vsParentSource = IntArray(nodeCount) { -1 }
    private val vsParentSign = IntArray(nodeCount)
    private val nodeDelta = DoubleArray(nodeCount)
    private val kclAccum = DoubleArray(nodeCount)
    private var vsIncidentEdges = IntArray(0)
    private var vsDeltaNodes = IntArray(0)

    private var useDense = false
    private var denseA = DoubleArray(0)
    private var denseL = DoubleArray(0)
    private var denseD = DoubleArray(0)
    private var denseX = DoubleArray(0)

    private var perm = IntArray(0)
    private var invPerm = IntArray(0)

    private var aColPtr = IntArray(0)
    private var aRowIdx = IntArray(0)
    private var aVal = DoubleArray(0)
    private var aDiag = DoubleArray(0)

    private var edgeDiagSlotP = IntArray(0)
    private var edgeDiagSlotN = IntArray(0)
    private var edgeOffSlot = IntArray(0)
    private var diagEdgePtr = IntArray(0)
    private var diagEdgeIdx = IntArray(0)
    private var offEdgePtr = IntArray(0)
    private var offEdgeIdx = IntArray(0)

    private var parent = IntArray(0)
    private var lColPtr = IntArray(0)
    private var lRowIdx = IntArray(0)
    private var lVal = DoubleArray(0)
    private var diag = DoubleArray(0)
    private var invDiag = DoubleArray(0)
    private var flagBase = 0

    private var workY = DoubleArray(0)
    private var workRhs = DoubleArray(0)
    private var workSol = DoubleArray(0)
    private var pattern = IntArray(0)
    private var flag = IntArray(0)
    private var lCursor = IntArray(0)
    private var cursorStamp = IntArray(0)
    private var dirtyNodeMark = IntArray(0)
    private var dirtyNodesBuf = IntArray(0)
    private var dirtyNodeCount = 0
    private var dirtyOffMark = IntArray(0)
    private var dirtyOffBuf = IntArray(0)
    private var dirtyOffCount = 0
    private var dirtyStamp = 0
    private var dirtyRowMark = IntArray(0)
    private var dirtyRowsBuf = IntArray(0)
    private var reachFlag = IntArray(0)
    private var reachStamp = 0

    var factorizationCount = 0L
        private set

    var partialFactorizationCount = 0L
        private set

    var partialRowsFactoredTotal = 0L
        private set

    var linearSolveCount = 0L
        private set

    var matrixNnz = 0
        private set

    var factorNnz = 0
        private set

    private var hasFactoredOnce = false
    private var vsDeltaDirty = true

    private val maxWoodburyK = 48
    private var baseEdgeCond = DoubleArray(0)
    private var wbCount = 0
    private var wbActiveCount = 0
    private var wbEdgeHandle = IntArray(0)
    private var wbSuperP = IntArray(0)
    private var wbSuperN = IntArray(0)
    private var wbEdgeToSlot = IntArray(0)
    private var wbZCols = emptyArray<DoubleArray>()
    private var wbW = DoubleArray(0)
    private var wbActiveIdx = IntArray(0)
    private var wbDeltaG = DoubleArray(0)
    private var wbLu = DoubleArray(0)
    private var wbPivot = IntArray(0)
    private var wbVec = DoubleArray(0)
    private var wbCorr = DoubleArray(0)
    private var wbTmpSol = DoubleArray(0)
    private var wbDirty = false
    private var wbValid = false
    private var wbPendingEdges = IntArray(0)
    private var wbPendingMark = IntArray(0)
    private var wbPendingCount = 0
    private var wbPendingStamp = 0
    private var wbCooldown = 0
    private var wbFailStreak = 0
    var woodburyUpdateCount = 0L
        private set

    var baseFactorizationGeneration = 0L
        private set

    private var wbPortProj = DoubleArray(0)
    private var wbPortQ = DoubleArray(0)
    private var portYPtr = IntArray(0)
    private var portYIdx = IntArray(0)
    private var portYVal = DoubleArray(0)

    fun isDenseMode(): Boolean = useDense

    fun registerVoltageSource(index: Int, nodeP: Int, nodeN: Int) {
        vsNodeP[index] = nodeP
        vsNodeN[index] = nodeN
    }

    fun setVoltageSourcePotential(index: Int, potential: Double) {
        if (vsPotentials[index] != potential) {
            vsPotentials[index] = potential
            vsDeltaDirty = true
        }
    }

    fun addCurrentKnown(nodeP: Int, nodeN: Int, deltaCurrent: Double) {
        if (nodeP >= 0) {
            knownNodeCurrents[nodeP] += deltaCurrent
        }

        if (nodeN >= 0) {
            knownNodeCurrents[nodeN] -= deltaCurrent
        }
    }

    fun registerConductance(nodeP: Int, nodeN: Int, initialConductance: Double): Int {
        if (nodeP == nodeN) {
            return -1
        }

        if (edgeCount == edgeCap) {
            edgeCap *= 2
            edgeNodeP = edgeNodeP.copyOf(edgeCap)
            edgeNodeN = edgeNodeN.copyOf(edgeCap)
            edgeCond = edgeCond.copyOf(edgeCap)
        }

        val handle = edgeCount++
        edgeNodeP[handle] = nodeP
        edgeNodeN[handle] = nodeN
        edgeCond[handle] = initialConductance
        return handle
    }

    fun updateConductance(handle: Int, newConductance: Double) {
        if (handle < 0 || edgeCond[handle] == newConductance) {
            return
        }

        edgeCond[handle] = newConductance

        if (!hasFactoredOnce || reducedCount == 0) {
            return
        }

        if (!useDense && handle < wbEdgeToSlot.size) {
            if (wbPendingMark[handle] != wbPendingStamp + 1) {
                wbPendingMark[handle] = wbPendingStamp + 1
                wbPendingEdges[wbPendingCount++] = handle
            }

            wbDirty = true
        }

        val dp = edgeDiagSlotP[handle]
        val dn = edgeDiagSlotN[handle]
        val off = edgeOffSlot[handle]

        if (dp >= 0 && dirtyNodeMark[dp] != dirtyStamp + 1) {
            dirtyNodeMark[dp] = dirtyStamp + 1
            dirtyNodesBuf[dirtyNodeCount++] = dp
        }

        if (dn >= 0 && dirtyNodeMark[dn] != dirtyStamp + 1) {
            dirtyNodeMark[dn] = dirtyStamp + 1
            dirtyNodesBuf[dirtyNodeCount++] = dn
        }

        if (off >= 0 && dirtyOffMark[off] != dirtyStamp + 1) {
            dirtyOffMark[off] = dirtyStamp + 1
            dirtyOffBuf[dirtyOffCount++] = off
        }
    }

    fun finishConstruction() {
        buildVoltageSourceForest()

        if (isSingularTopology || reducedCount == 0) {
            return
        }

        useDense = reducedCount <= denseThreshold

        if (useDense) {
            buildDenseStructures()
        }
        else {
            buildSparseStructures()
        }
    }

    private fun buildVoltageSourceForest() {
        val total = nodeCount + 1
        val groundIdx = nodeCount
        val ufParent = IntArray(total) { it }

        fun ufFind(x: Int): Int {
            var r = x

            while (ufParent[r] != r) {
                ufParent[r] = ufParent[ufParent[r]]
                r = ufParent[r]
            }

            return r
        }

        val vsAdjHead = IntArray(total) { -1 }
        val vsAdjTo = IntArray(potentialSourceCount * 2)
        val vsAdjSrc = IntArray(potentialSourceCount * 2)
        val vsAdjSign = IntArray(potentialSourceCount * 2)
        val vsAdjNext = IntArray(potentialSourceCount * 2)
        var adjPos = 0

        for (k in 0 until potentialSourceCount) {
            val u = if (vsNodeP[k] < 0) groundIdx else vsNodeP[k]
            val v = if (vsNodeN[k] < 0) groundIdx else vsNodeN[k]
            val ru = ufFind(u)
            val rv = ufFind(v)

            if (ru == rv) {
                isSingularTopology = true
                return
            }

            ufParent[ru] = rv

            vsAdjTo[adjPos] = u
            vsAdjSrc[adjPos] = k
            vsAdjSign[adjPos] = 1
            vsAdjNext[adjPos] = vsAdjHead[v]
            vsAdjHead[v] = adjPos++

            vsAdjTo[adjPos] = v
            vsAdjSrc[adjPos] = k
            vsAdjSign[adjPos] = -1
            vsAdjNext[adjPos] = vsAdjHead[u]
            vsAdjHead[u] = adjPos++
        }

        val visited = BooleanArray(total)
        val queue = IntArray(total)
        val bfsNodes = ArrayList<Int>()
        val deltaNodes = ArrayList<Int>()

        fun bfsTree(root: Int, superId: Int) {
            var qHead = 0
            var qTail = 0
            visited[root] = true
            queue[qTail++] = root

            if (root < nodeCount) {
                nodeSuper[root] = superId
                isVsNode[root] = vsAdjHead[root] != -1
            }

            while (qHead < qTail) {
                val cur = queue[qHead++]
                var e = vsAdjHead[cur]

                while (e != -1) {
                    val nxt = vsAdjTo[e]

                    if (!visited[nxt]) {
                        visited[nxt] = true
                        queue[qTail++] = nxt

                        if (nxt < nodeCount) {
                            nodeSuper[nxt] = superId
                            isVsNode[nxt] = true
                            vsParentNode[nxt] = if (cur == groundIdx) -1 else cur
                            vsParentSource[nxt] = vsAdjSrc[e]
                            vsParentSign[nxt] = vsAdjSign[e]
                            bfsNodes.add(nxt)
                            deltaNodes.add(nxt)
                        }
                    }

                    e = vsAdjNext[e]
                }
            }
        }

        bfsTree(groundIdx, -1)

        var nextSuper = 0

        for (u in 0 until nodeCount) {
            if (!visited[u]) {
                if (vsAdjHead[u] == -1) {
                    visited[u] = true
                    nodeSuper[u] = nextSuper++
                }
                else {
                    bfsTree(u, nextSuper++)
                }
            }
        }

        reducedCount = nextSuper
        vsTreeBfsNodes = bfsNodes.toIntArray()
        vsDeltaNodes = deltaNodes.toIntArray()

        val inc = ArrayList<Int>()

        for (h in 0 until edgeCount) {
            val p = edgeNodeP[h]
            val n = edgeNodeN[h]
            val touchesVs = (p >= 0 && isVsNode[p]) || (n >= 0 && isVsNode[n])

            if (touchesVs) {
                inc.add(h)
            }
        }

        vsIncidentEdges = inc.toIntArray()
        vsDeltaDirty = true
    }

    private fun buildDenseStructures() {
        val n = reducedCount
        denseA = DoubleArray(n * n)
        denseL = DoubleArray(n * n)
        denseD = DoubleArray(n)
        denseX = DoubleArray(n)
        workRhs = DoubleArray(n)

        edgeDiagSlotP = IntArray(edgeCount) { -1 }
        edgeDiagSlotN = IntArray(edgeCount) { -1 }
        edgeOffSlot = IntArray(edgeCount) { -1 }

        val diagLists = Array(n) { ArrayList<Int>() }
        val offLists = Array(n * n) { ArrayList<Int>() }

        for (h in 0 until edgeCount) {
            val p = edgeNodeP[h]
            val nNode = edgeNodeN[h]
            val sp = if (p >= 0) nodeSuper[p] else -1
            val sn = if (nNode >= 0) nodeSuper[nNode] else -1

            if (sp == sn) {
                continue
            }

            if (sp >= 0) {
                edgeDiagSlotP[h] = sp
                diagLists[sp].add(h)
            }

            if (sn >= 0) {
                edgeDiagSlotN[h] = sn
                diagLists[sn].add(h)
            }

            if (sp >= 0 && sn >= 0) {
                val r = if (sp > sn) sp else sn
                val c = if (sp > sn) sn else sp
                val slot = r * n + c
                edgeOffSlot[h] = slot
                offLists[slot].add(h)
            }
        }

        diagEdgePtr = IntArray(n + 1)
        var dTotal = 0

        for (i in 0 until n) {
            diagEdgePtr[i] = dTotal
            dTotal += diagLists[i].size
        }

        diagEdgePtr[n] = dTotal
        diagEdgeIdx = IntArray(dTotal)

        for (i in 0 until n) {
            var pos = diagEdgePtr[i]

            for (h in diagLists[i]) {
                diagEdgeIdx[pos++] = h
            }
        }

        offEdgePtr = IntArray(n * n + 1)
        var oTotal = 0

        for (slot in 0 until n * n) {
            offEdgePtr[slot] = oTotal
            oTotal += offLists[slot].size
        }

        offEdgePtr[n * n] = oTotal
        offEdgeIdx = IntArray(oTotal)

        for (slot in 0 until n * n) {
            var pos = offEdgePtr[slot]

            for (h in offLists[slot]) {
                offEdgeIdx[pos++] = h
            }
        }

        dirtyNodeMark = IntArray(n)
        dirtyNodesBuf = IntArray(n)
        dirtyOffMark = IntArray(n * n)
        dirtyOffBuf = IntArray(n * n)

        rebuildAllDenseEntries()

        var nnz = n

        for (r in 0 until n) {
            for (c in 0 until r) {
                if (denseA[r * n + c] != 0.0) {
                    nnz += 2
                }
            }
        }

        matrixNnz = nnz
        factorNnz = n * (n + 1) / 2
    }

    private fun rebuildAllDenseEntries() {
        val n = reducedCount
        Arrays.fill(denseA, 0.0)

        for (i in 0 until n) {
            var sum = 0.0

            for (p in diagEdgePtr[i] until diagEdgePtr[i + 1]) {
                sum += edgeCond[diagEdgeIdx[p]]
            }

            denseA[i * n + i] = sum
        }

        if (spiceLeakageConductance > 0.0) {
            for (u in 0 until nodeCount) {
                val su = nodeSuper[u]

                if (su >= 0) {
                    denseA[su * n + su] += spiceLeakageConductance
                }
            }
        }

        for (r in 1 until n) {
            for (c in 0 until r) {
                val slot = r * n + c
                val start = offEdgePtr[slot]
                val end = offEdgePtr[slot + 1]

                if (start < end) {
                    var sum = 0.0

                    for (p in start until end) {
                        sum += edgeCond[offEdgeIdx[p]]
                    }

                    denseA[slot] = -sum
                    denseA[c * n + r] = -sum
                }
            }
        }
    }

    private fun buildSparseStructures() {
        val n = reducedCount

        val degTemp = IntArray(n)

        for (h in 0 until edgeCount) {
            val p = edgeNodeP[h]
            val nNode = edgeNodeN[h]
            val sp = if (p >= 0) nodeSuper[p] else -1
            val sn = if (nNode >= 0) nodeSuper[nNode] else -1

            if (sp >= 0 && sn >= 0 && sp != sn) {
                degTemp[sp]++
                degTemp[sn]++
            }
        }

        val rawPtr = IntArray(n + 1)

        for (i in 0 until n) {
            rawPtr[i + 1] = rawPtr[i] + degTemp[i]
        }

        val rawIdx = IntArray(rawPtr[n])
        val fill = rawPtr.copyOf(n)

        for (h in 0 until edgeCount) {
            val p = edgeNodeP[h]
            val nNode = edgeNodeN[h]
            val sp = if (p >= 0) nodeSuper[p] else -1
            val sn = if (nNode >= 0) nodeSuper[nNode] else -1

            if (sp >= 0 && sn >= 0 && sp != sn) {
                rawIdx[fill[sp]++] = sn
                rawIdx[fill[sn]++] = sp
            }
        }

        val adjPtr = IntArray(n + 1)
        val mark = IntArray(n) { -1 }
        val dedupTmp = IntArray(rawIdx.size)
        var dedupPos = 0

        for (u in 0 until n) {
            adjPtr[u] = dedupPos

            for (p in rawPtr[u] until rawPtr[u + 1]) {
                val v = rawIdx[p]

                if (mark[v] != u) {
                    mark[v] = u
                    dedupTmp[dedupPos++] = v
                }
            }
        }

        adjPtr[n] = dedupPos
        val adjIdx = dedupTmp.copyOf(dedupPos)

        perm = MinimumDegreeOrdering.compute(n, adjPtr, adjIdx)
        invPerm = IntArray(n)

        for (orig in 0 until n) {
            invPerm[perm[orig]] = orig
        }

        val upperCounts = IntArray(n)

        for (origU in 0 until n) {
            val pu = perm[origU]

            for (p in adjPtr[origU] until adjPtr[origU + 1]) {
                val pv = perm[adjIdx[p]]

                if (pv < pu) {
                    upperCounts[pu]++
                }
            }
        }

        aColPtr = IntArray(n + 1)

        for (k in 0 until n) {
            aColPtr[k + 1] = aColPtr[k] + upperCounts[k]
        }

        val upperNnz = aColPtr[n]
        aRowIdx = IntArray(upperNnz)
        aVal = DoubleArray(upperNnz)
        aDiag = DoubleArray(n)
        val colFill = aColPtr.copyOf(n)

        for (origU in 0 until n) {
            val pu = perm[origU]

            for (p in adjPtr[origU] until adjPtr[origU + 1]) {
                val pv = perm[adjIdx[p]]

                if (pv < pu) {
                    aRowIdx[colFill[pu]++] = pv
                }
            }
        }

        for (k in 0 until n) {
            Arrays.sort(aRowIdx, aColPtr[k], aColPtr[k + 1])
        }

        edgeDiagSlotP = IntArray(edgeCount) { -1 }
        edgeDiagSlotN = IntArray(edgeCount) { -1 }
        edgeOffSlot = IntArray(edgeCount) { -1 }

        val diagCounts = IntArray(n)
        val offCounts = IntArray(upperNnz)

        for (h in 0 until edgeCount) {
            val p = edgeNodeP[h]
            val nNode = edgeNodeN[h]
            val sp = if (p >= 0) nodeSuper[p] else -1
            val sn = if (nNode >= 0) nodeSuper[nNode] else -1

            if (sp == sn) {
                continue
            }

            if (sp >= 0) {
                val pp = perm[sp]
                edgeDiagSlotP[h] = pp
                diagCounts[pp]++
            }

            if (sn >= 0) {
                val pn = perm[sn]
                edgeDiagSlotN[h] = pn
                diagCounts[pn]++
            }

            if (sp >= 0 && sn >= 0) {
                val pp = perm[sp]
                val pn = perm[sn]
                val row = if (pp < pn) pp else pn
                val col = if (pp < pn) pn else pp
                val slot = Arrays.binarySearch(aRowIdx, aColPtr[col], aColPtr[col + 1], row)
                edgeOffSlot[h] = slot
                offCounts[slot]++
            }
        }

        diagEdgePtr = IntArray(n + 1)

        for (k in 0 until n) {
            diagEdgePtr[k + 1] = diagEdgePtr[k] + diagCounts[k]
        }

        diagEdgeIdx = IntArray(diagEdgePtr[n])
        val dFill = diagEdgePtr.copyOf(n)

        offEdgePtr = IntArray(upperNnz + 1)

        for (s in 0 until upperNnz) {
            offEdgePtr[s + 1] = offEdgePtr[s] + offCounts[s]
        }

        offEdgeIdx = IntArray(offEdgePtr[upperNnz])
        val oFill = offEdgePtr.copyOf(upperNnz)

        for (h in 0 until edgeCount) {
            val dp = edgeDiagSlotP[h]

            if (dp >= 0) {
                diagEdgeIdx[dFill[dp]++] = h
            }

            val dn = edgeDiagSlotN[h]

            if (dn >= 0) {
                diagEdgeIdx[dFill[dn]++] = h
            }

            val off = edgeOffSlot[h]

            if (off >= 0) {
                offEdgeIdx[oFill[off]++] = h
            }
        }

        val superNodeMultiplicity = IntArray(n)

        for (u in 0 until nodeCount) {
            val su = nodeSuper[u]

            if (su >= 0) {
                superNodeMultiplicity[perm[su]]++
            }
        }

        this.diagLeakage = DoubleArray(n) { k -> superNodeMultiplicity[k] * spiceLeakageConductance }

        parent = IntArray(n) { -1 }
        val lColLen = IntArray(n)
        flag = IntArray(n) { -1 }

        for (k in 0 until n) {
            parent[k] = -1
            flag[k] = k

            for (p in aColPtr[k] until aColPtr[k + 1]) {
                var i = aRowIdx[p]

                while (flag[i] != k) {
                    if (parent[i] == -1) {
                        parent[i] = k
                    }

                    lColLen[i]++
                    flag[i] = k
                    i = parent[i]
                }
            }
        }

        lColPtr = IntArray(n + 1)

        for (j in 0 until n) {
            lColPtr[j + 1] = lColPtr[j] + lColLen[j]
        }

        val lNnz = lColPtr[n]
        lRowIdx = IntArray(lNnz)
        lVal = DoubleArray(lNnz)
        diag = DoubleArray(n)
        invDiag = DoubleArray(n)
        flagBase = n
        lCursor = lColPtr.copyOf(n)

        Arrays.fill(flag, -1)

        for (k in 0 until n) {
            flag[k] = k

            for (p in aColPtr[k] until aColPtr[k + 1]) {
                var i = aRowIdx[p]

                while (flag[i] != k) {
                    lRowIdx[lCursor[i]++] = k
                    flag[i] = k
                    i = parent[i]
                }
            }
        }

        workY = DoubleArray(n)
        workRhs = DoubleArray(n)
        workSol = DoubleArray(n)
        pattern = IntArray(n)
        cursorStamp = IntArray(n)
        dirtyNodeMark = IntArray(n)
        dirtyNodesBuf = IntArray(n)
        dirtyOffMark = IntArray(upperNnz)
        dirtyOffBuf = IntArray(upperNnz)
        dirtyRowMark = IntArray(n)
        dirtyRowsBuf = IntArray(n)
        reachFlag = IntArray(n)

        baseEdgeCond = DoubleArray(edgeCount)
        wbEdgeToSlot = IntArray(edgeCount) { -1 }
        wbPendingEdges = IntArray(edgeCount)
        wbPendingMark = IntArray(edgeCount)
        wbTmpSol = DoubleArray(n)
        wbCount = 0
        wbActiveCount = 0
        wbValid = false
        wbDirty = false

        rebuildAllSparseEntries()

        matrixNnz = n + 2 * upperNnz
        factorNnz = n + lNnz
    }

    private var diagLeakage = DoubleArray(0)

    private fun rebuildAllSparseEntries() {
        val n = reducedCount

        for (k in 0 until n) {
            var sum = diagLeakage[k]

            for (p in diagEdgePtr[k] until diagEdgePtr[k + 1]) {
                sum += edgeCond[diagEdgeIdx[p]]
            }

            aDiag[k] = sum
        }

        for (s in aVal.indices) {
            var sum = 0.0

            for (p in offEdgePtr[s] until offEdgePtr[s + 1]) {
                sum += edgeCond[offEdgeIdx[p]]
            }

            aVal[s] = -sum
        }
    }

    private fun applyDirtyEntriesToSparseA() {
        for (idx in 0 until dirtyNodeCount) {
            val k = dirtyNodesBuf[idx]
            var sum = diagLeakage[k]

            for (p in diagEdgePtr[k] until diagEdgePtr[k + 1]) {
                sum += edgeCond[diagEdgeIdx[p]]
            }

            aDiag[k] = sum
        }

        for (idx in 0 until dirtyOffCount) {
            val s = dirtyOffBuf[idx]
            var sum = 0.0

            for (p in offEdgePtr[s] until offEdgePtr[s + 1]) {
                sum += edgeCond[offEdgeIdx[p]]
            }

            aVal[s] = -sum
        }
    }

    private fun applyDirtyEntriesToDenseA() {
        val n = reducedCount

        for (idx in 0 until dirtyNodeCount) {
            val i = dirtyNodesBuf[idx]
            var sum = 0.0

            for (p in diagEdgePtr[i] until diagEdgePtr[i + 1]) {
                sum += edgeCond[diagEdgeIdx[p]]
            }

            denseA[i * n + i] = sum
        }

        if (spiceLeakageConductance > 0.0 && dirtyNodeCount > 0) {
            for (u in 0 until nodeCount) {
                val su = nodeSuper[u]

                if (su >= 0 && dirtyNodeMark[su] == dirtyStamp + 1) {
                    denseA[su * n + su] += spiceLeakageConductance
                }
            }
        }

        for (idx in 0 until dirtyOffCount) {
            val slot = dirtyOffBuf[idx]
            var sum = 0.0

            for (p in offEdgePtr[slot] until offEdgePtr[slot + 1]) {
                sum += edgeCond[offEdgeIdx[p]]
            }

            val r = slot / n
            val c = slot % n
            denseA[slot] = -sum
            denseA[c * n + r] = -sum
        }
    }

    fun factorize(): Boolean {
        if (isSingularTopology) {
            return false
        }

        if (reducedCount == 0) {
            hasFactoredOnce = true
            factorizationCount++
            return true
        }

        if (useDense) {
            if (!hasFactoredOnce) {
                rebuildAllDenseEntries()
            }
            else if (dirtyNodeCount > 0 || dirtyOffCount > 0) {
                applyDirtyEntriesToDenseA()
                dirtyStamp++
                dirtyNodeCount = 0
                dirtyOffCount = 0
            }

            factorizationCount++
            val ok = factorDenseLdlt()

            if (ok) {
                hasFactoredOnce = true
                baseFactorizationGeneration++
            }

            return ok
        }

        if (!hasFactoredOnce) {
            rebuildAllSparseEntries()
            dirtyStamp++
            dirtyNodeCount = 0
            dirtyOffCount = 0
            factorizationCount++
            val ok = factorSparseFull()

            if (ok) {
                hasFactoredOnce = true
                baseFactorizationGeneration++
                snapshotWoodburyBase()
            }

            return ok
        }

        if (dirtyNodeCount == 0 && dirtyOffCount == 0 && !wbDirty) {
            return true
        }

        if (wbCooldown > 0) {
            wbCooldown--
        }
        else if (tryUpdateWoodbury()) {
            wbFailStreak = 0
            woodburyUpdateCount++
            return true
        }
        else {
            wbFailStreak++

            if (wbPendingCount > maxWoodburyK || wbFailStreak >= 2) {
                wbCooldown = 20
                wbFailStreak = 0
            }
        }

        applyDirtyEntriesToSparseA()
        dirtyStamp++
        val ok = factorSparsePartial()
        dirtyNodeCount = 0
        dirtyOffCount = 0

        if (ok) {
            baseFactorizationGeneration++
            snapshotWoodburyBase()
        }

        return ok
    }

    private fun snapshotWoodburyBase() {
        System.arraycopy(edgeCond, 0, baseEdgeCond, 0, edgeCount)
        Arrays.fill(wbEdgeToSlot, -1)
        wbCount = 0
        wbActiveCount = 0
        wbValid = false
        wbDirty = false
        wbPendingStamp++
        wbPendingCount = 0
    }

    private fun ensureWoodburyWorkspace() {
        if (wbEdgeHandle.size == maxWoodburyK) {
            return
        }

        wbEdgeHandle = IntArray(maxWoodburyK)
        wbSuperP = IntArray(maxWoodburyK)
        wbSuperN = IntArray(maxWoodburyK)
        wbZCols = Array(maxWoodburyK) { DoubleArray(0) }
        wbW = DoubleArray(maxWoodburyK * maxWoodburyK)
        wbActiveIdx = IntArray(maxWoodburyK)
        wbDeltaG = DoubleArray(maxWoodburyK)
        wbLu = DoubleArray(maxWoodburyK * maxWoodburyK)
        wbPivot = IntArray(maxWoodburyK)
        wbVec = DoubleArray(maxWoodburyK)
        wbCorr = DoubleArray(maxWoodburyK)
    }

    private fun tryUpdateWoodbury(): Boolean {
        val n = reducedCount

        if (n <= denseThreshold) {
            return false
        }

        var newSlotsNeeded = 0

        for (idx in 0 until wbPendingCount) {
            val h = wbPendingEdges[idx]
            val p = edgeNodeP[h]
            val nNode = edgeNodeN[h]
            val sp = if (p >= 0) nodeSuper[p] else -1
            val sn = if (nNode >= 0) nodeSuper[nNode] else -1

            if (sp != sn) {
                val gNew = edgeCond[h]
                val gBase = baseEdgeCond[h]

                if (gNew > gBase * 1e4 || gBase > gNew * 1e4) {
                    return false
                }

                if (wbEdgeToSlot[h] < 0) {
                    newSlotsNeeded++

                    if (wbCount + newSlotsNeeded > maxWoodburyK) {
                        return false
                    }
                }
            }
        }

        ensureWoodburyWorkspace()

        for (idx in 0 until wbPendingCount) {
            val h = wbPendingEdges[idx]
            val p = edgeNodeP[h]
            val nNode = edgeNodeN[h]
            val sp = if (p >= 0) nodeSuper[p] else -1
            val sn = if (nNode >= 0) nodeSuper[nNode] else -1

            if (sp == sn) {
                continue
            }

            var slot = wbEdgeToSlot[h]

            if (slot < 0) {
                if (wbCount >= maxWoodburyK) {
                    return false
                }

                slot = wbCount++
                wbEdgeToSlot[h] = slot
                wbEdgeHandle[slot] = h
                wbSuperP[slot] = sp
                wbSuperN[slot] = sn

                if (wbZCols[slot].size != n) {
                    wbZCols[slot] = DoubleArray(n)
                }

                val zCol = wbZCols[slot]
                Arrays.fill(zCol, 0.0)

                if (sp >= 0) {
                    zCol[sp] = 1.0
                }

                if (sn >= 0) {
                    zCol[sn] = -1.0
                }

                linearSolveCount++
                solveReducedBaseOnly(zCol)

                for (i in 0..slot) {
                    val pi = wbSuperP[i]
                    val ni = wbSuperN[i]
                    val wij = (if (pi >= 0) zCol[pi] else 0.0) - (if (ni >= 0) zCol[ni] else 0.0)
                    wbW[i * maxWoodburyK + slot] = wij
                    wbW[slot * maxWoodburyK + i] = wij
                }
            }
        }

        wbPendingStamp++
        wbPendingCount = 0
        wbDirty = false

        var active = 0

        for (slot in 0 until wbCount) {
            val h = wbEdgeHandle[slot]
            val dg = edgeCond[h] - baseEdgeCond[h]

            if (dg != 0.0) {
                val wii = wbW[slot * maxWoodburyK + slot]
                val factor = 1.0 + dg * wii

                if (factor < 1e-3 || abs(dg * wii) > 1e6) {
                    return false
                }

                wbActiveIdx[active] = slot
                wbDeltaG[active] = dg
                active++
            }
        }

        wbActiveCount = active

        if (active == 0) {
            wbValid = false
            return true
        }

        val k = active

        if (k == 1) {
            val slot = wbActiveIdx[0]
            val denom = 1.0 + wbW[slot * maxWoodburyK + slot] * wbDeltaG[0]

            if (denom < 1e-4 || !denom.isFinite()) {
                return false
            }

            wbLu[0] = denom
            wbValid = true
            return true
        }

        for (i in 0 until k) {
            val si = wbActiveIdx[i]
            val dgi = wbDeltaG[i]
            val rowOff = i * k

            for (j in 0 until k) {
                val sj = wbActiveIdx[j]
                val wVal = wbW[si * maxWoodburyK + sj]
                wbLu[rowOff + j] = (if (i == j) 1.0 else 0.0) + dgi * wVal
            }

            wbPivot[i] = i
        }

        for (c in 0 until k) {
            var maxRow = c
            var maxVal = abs(wbLu[c * k + c])

            for (r in c + 1 until k) {
                val v = abs(wbLu[r * k + c])

                if (v > maxVal) {
                    maxVal = v
                    maxRow = r
                }
            }

            if (maxVal < 1e-6 || !maxVal.isFinite()) {
                return false
            }

            if (maxRow != c) {
                val tmpP = wbPivot[c]
                wbPivot[c] = wbPivot[maxRow]
                wbPivot[maxRow] = tmpP
                val rowC = c * k
                val rowM = maxRow * k

                for (j in 0 until k) {
                    val tmp = wbLu[rowC + j]
                    wbLu[rowC + j] = wbLu[rowM + j]
                    wbLu[rowM + j] = tmp
                }
            }

            val rowC = c * k
            val invDiag = 1.0 / wbLu[rowC + c]

            for (r in c + 1 until k) {
                val rowR = r * k
                val mult = wbLu[rowR + c] * invDiag
                wbLu[rowR + c] = mult

                if (mult != 0.0) {
                    for (j in c + 1 until k) {
                        wbLu[rowR + j] -= mult * wbLu[rowC + j]
                    }
                }
            }
        }

        wbValid = true
        return true
    }

    private fun solveWoodburySmallSystem(k: Int) {
        for (i in 0 until k) {
            wbCorr[i] = wbVec[wbPivot[i]]
        }

        for (i in 0 until k) {
            val rowI = i * k
            var sum = wbCorr[i]

            for (j in 0 until i) {
                sum -= wbLu[rowI + j] * wbCorr[j]
            }

            wbCorr[i] = sum
        }

        for (i in k - 1 downTo 0) {
            val rowI = i * k
            var sum = wbCorr[i]

            for (j in i + 1 until k) {
                sum -= wbLu[rowI + j] * wbCorr[j]
            }

            wbCorr[i] = sum / wbLu[rowI + i]
        }
    }

    private fun applyWoodburyCorrection(sol: DoubleArray) {
        val k = wbActiveCount

        if (!wbValid || k == 0) {
            return
        }

        val n = reducedCount

        if (k == 1) {
            val slot = wbActiveIdx[0]
            val sp = wbSuperP[slot]
            val sn = wbSuperN[slot]
            val drop = (if (sp >= 0) sol[sp] else 0.0) - (if (sn >= 0) sol[sn] else 0.0)
            val coeff = (wbDeltaG[0] * drop) / wbLu[0]
            val zCol = wbZCols[slot]

            for (i in 0 until n) {
                sol[i] -= coeff * zCol[i]
            }

            return
        }

        for (i in 0 until k) {
            val slot = wbActiveIdx[i]
            val sp = wbSuperP[slot]
            val sn = wbSuperN[slot]
            val drop = (if (sp >= 0) sol[sp] else 0.0) - (if (sn >= 0) sol[sn] else 0.0)
            wbVec[i] = wbDeltaG[i] * drop
        }

        solveWoodburySmallSystem(k)

        var j = 0

        while (j + 3 < k) {
            val c0 = wbCorr[j]
            val c1 = wbCorr[j + 1]
            val c2 = wbCorr[j + 2]
            val c3 = wbCorr[j + 3]
            val z0 = wbZCols[wbActiveIdx[j]]
            val z1 = wbZCols[wbActiveIdx[j + 1]]
            val z2 = wbZCols[wbActiveIdx[j + 2]]
            val z3 = wbZCols[wbActiveIdx[j + 3]]

            for (i in 0 until n) {
                sol[i] -= c0 * z0[i] + c1 * z1[i] + c2 * z2[i] + c3 * z3[i]
            }

            j += 4
        }

        while (j < k) {
            val coeff = wbCorr[j]

            if (coeff != 0.0) {
                val zCol = wbZCols[wbActiveIdx[j]]

                for (i in 0 until n) {
                    sol[i] -= coeff * zCol[i]
                }
            }

            j++
        }
    }

    private fun solveReducedBaseOnly(rhs: DoubleArray) {
        val n = reducedCount
        val sol = workSol
        val pArr = invPerm
        val lPtr = lColPtr
        val lRow = lRowIdx
        val lV = lVal
        val invD = invDiag

        for (k in 0 until n) {
            sol[k] = rhs[pArr[k]]
        }

        for (j in 0 until n) {
            val yj = sol[j]

            if (yj != 0.0) {
                for (p in lPtr[j] until lPtr[j + 1]) {
                    sol[lRow[p]] -= lV[p] * yj
                }
            }
        }

        for (j in 0 until n) {
            sol[j] *= invD[j]
        }

        for (j in n - 1 downTo 0) {
            var xj = sol[j]

            for (p in lPtr[j] until lPtr[j + 1]) {
                xj -= lV[p] * sol[lRow[p]]
            }

            sol[j] = xj
        }

        for (k in 0 until n) {
            rhs[pArr[k]] = sol[k]
        }
    }

    private fun factorDenseLdlt(): Boolean {
        val n = reducedCount
        val a = denseA
        val l = denseL
        val d = denseD

        for (k in 0 until n) {
            val rowK = k * n
            var sumD = a[rowK + k]

            for (j in 0 until k) {
                val lkj = l[rowK + j]
                sumD -= lkj * lkj * d[j]
            }

            if (sumD <= 0.0 || !sumD.isFinite()) {
                return false
            }

            d[k] = sumD
            val invDk = 1.0 / sumD

            for (i in k + 1 until n) {
                val rowI = i * n
                var sum = a[rowI + k]

                for (j in 0 until k) {
                    sum -= l[rowI + j] * l[rowK + j] * d[j]
                }

                l[rowI + k] = sum * invDk
            }
        }

        return true
    }

    private fun factorSparseFull(): Boolean {
        val n = reducedCount
        val aCol = aColPtr
        val aRow = aRowIdx
        val aV = aVal
        val aD = aDiag
        val par = parent
        val lPtr = lColPtr
        val lRow = lRowIdx
        val lV = lVal
        val dArr = diag
        val invD = invDiag
        val y = workY
        val pat = pattern
        val flg = flag
        val cur = lCursor

        if (flagBase > Int.MAX_VALUE - n - 1) {
            Arrays.fill(flg, -1)
            flagBase = 0
        }

        val fBase = flagBase
        flagBase += n

        for (k in 0 until n) {
            val kMark = fBase + k
            y[k] = 0.0
            var top = n
            flg[k] = kMark
            cur[k] = lPtr[k]

            val colStart = aCol[k]
            val colEnd = aCol[k + 1]

            for (p in colStart until colEnd) {
                val i = aRow[p]
                y[i] = aV[p]
                var len = 0
                var j = i

                while (flg[j] != kMark) {
                    pat[len++] = j
                    flg[j] = kMark
                    j = par[j]
                }

                while (len > 0) {
                    pat[--top] = pat[--len]
                }
            }

            var dk = aD[k]

            for (idx in top until n) {
                val i = pat[idx]
                val yi = y[i]
                y[i] = 0.0
                val lStart = lPtr[i]
                val lEnd = cur[i]
                val lki = yi * invD[i]
                dk -= lki * yi

                for (p in lStart until lEnd) {
                    y[lRow[p]] -= lV[p] * yi
                }

                lV[lEnd] = lki
                cur[i] = lEnd + 1
            }

            if (dk <= 0.0 || !dk.isFinite()) {
                return false
            }

            dArr[k] = dk
            invD[k] = 1.0 / dk
        }

        return true
    }

    private fun sortIntRangeInPlace(arr: IntArray, count: Int) {
        var gap = 1

        while (gap < count / 3) {
            gap = gap * 3 + 1
        }

        while (gap >= 1) {
            for (i in gap until count) {
                val v = arr[i]
                var j = i

                while (j >= gap && arr[j - gap] > v) {
                    arr[j] = arr[j - gap]
                    j -= gap
                }

                arr[j] = v
            }

            gap /= 3
        }
    }

    private fun factorSparsePartial(): Boolean {
        val n = reducedCount
        val par = parent
        val stamp = dirtyStamp

        var rowCount = 0

        for (idx in 0 until dirtyNodeCount) {
            var k = dirtyNodesBuf[idx]

            while (k != -1 && dirtyRowMark[k] != stamp) {
                dirtyRowMark[k] = stamp
                dirtyRowsBuf[rowCount++] = k
                k = par[k]
            }
        }

        if (rowCount * 5 >= n * 3) {
            factorizationCount++
            return factorSparseFull()
        }

        partialFactorizationCount++
        partialRowsFactoredTotal += rowCount

        sortIntRangeInPlace(dirtyRowsBuf, rowCount)

        val aCol = aColPtr
        val aRow = aRowIdx
        val aV = aVal
        val aD = aDiag
        val lPtr = lColPtr
        val lRow = lRowIdx
        val lV = lVal
        val dArr = diag
        val invD = invDiag
        val y = workY
        val pat = pattern
        val flg = flag
        val cur = lCursor
        val cStamp = cursorStamp

        if (flagBase > Int.MAX_VALUE - n - 1) {
            Arrays.fill(flg, -1)
            flagBase = 0
        }

        val fBase = flagBase
        flagBase += n

        for (rIdx in 0 until rowCount) {
            val k = dirtyRowsBuf[rIdx]
            val kMark = fBase + k
            y[k] = 0.0
            var top = n
            flg[k] = kMark

            val colStart = aCol[k]
            val colEnd = aCol[k + 1]

            for (p in colStart until colEnd) {
                val i = aRow[p]
                y[i] = aV[p]
                var len = 0
                var j = i

                while (flg[j] != kMark) {
                    pat[len++] = j
                    flg[j] = kMark
                    j = par[j]
                }

                while (len > 0) {
                    pat[--top] = pat[--len]
                }
            }

            var dk = aD[k]

            for (idx in top until n) {
                val i = pat[idx]
                val yi = y[i]
                y[i] = 0.0
                val lStart = lPtr[i]
                val colLimit = lPtr[i + 1]

                if (cStamp[i] != stamp) {
                    cStamp[i] = stamp
                    cur[i] = lStart
                }

                var pos = cur[i]

                if (pos < colLimit && lRow[pos] < k) {
                    if (colLimit - pos > 16) {
                        pos = Arrays.binarySearch(lRow, pos, colLimit, k)
                    }
                    else {
                        while (lRow[pos] < k) {
                            pos++
                        }
                    }
                }

                val lki = yi * invD[i]
                dk -= lki * yi

                for (p in lStart until pos) {
                    y[lRow[p]] -= lV[p] * yi
                }

                lV[pos] = lki
                cur[i] = pos + 1
            }

            if (dk <= 0.0 || !dk.isFinite()) {
                return false
            }

            dArr[k] = dk
            invD[k] = 1.0 / dk
        }

        return true
    }

    private fun updateVoltageSourceDeltas() {
        if (!vsDeltaDirty) {
            return
        }

        val order = vsTreeBfsNodes

        for (i in order.indices) {
            val u = order[i]
            val par = vsParentNode[u]
            val parDelta = if (par < 0) 0.0 else nodeDelta[par]
            nodeDelta[u] = parDelta + vsParentSign[u] * vsPotentials[vsParentSource[u]]
        }

        vsDeltaDirty = false
    }

    fun solveMainSystem() {
        linearSolveCount++

        if (potentialSourceCount > 0) {
            updateVoltageSourceDeltas()
        }

        val n = reducedCount

        if (n > 0) {
            val rhs = workRhs
            Arrays.fill(rhs, 0.0)

            for (u in 0 until nodeCount) {
                val su = nodeSuper[u]

                if (su >= 0) {
                    val curr = knownNodeCurrents[u]

                    if (curr != 0.0) {
                        rhs[su] += curr
                    }
                }
            }

            if (potentialSourceCount > 0) {
                val inc = vsIncidentEdges

                for (i in inc.indices) {
                    val h = inc[i]
                    val p = edgeNodeP[h]
                    val nNode = edgeNodeN[h]
                    val dp = if (p >= 0) nodeDelta[p] else 0.0
                    val dn = if (nNode >= 0) nodeDelta[nNode] else 0.0
                    val diff = dp - dn

                    if (diff != 0.0) {
                        val sp = if (p >= 0) nodeSuper[p] else -1
                        val sn = if (nNode >= 0) nodeSuper[nNode] else -1

                        if (sp != sn) {
                            val shift = edgeCond[h] * diff

                            if (sp >= 0) {
                                rhs[sp] -= shift
                            }

                            if (sn >= 0) {
                                rhs[sn] += shift
                            }
                        }
                    }
                }

                if (spiceLeakageConductance > 0.0) {
                    val dNodes = vsDeltaNodes

                    for (i in dNodes.indices) {
                        val u = dNodes[i]
                        val su = nodeSuper[u]

                        if (su >= 0) {
                            rhs[su] -= spiceLeakageConductance * nodeDelta[u]
                        }
                    }
                }
            }

            val sol = solveReducedInPlace(rhs)

            for (u in 0 until nodeCount) {
                val su = nodeSuper[u]
                val baseV = if (su >= 0) sol[su] else 0.0
                nodePotentials[u] = baseV + nodeDelta[u]
            }
        }
        else {
            for (u in 0 until nodeCount) {
                nodePotentials[u] = nodeDelta[u]
            }
        }

        if (potentialSourceCount > 0) {
            recoverVoltageSourceCurrents()
        }
    }

    private fun solveReducedInPlace(rhs: DoubleArray): DoubleArray {
        val n = reducedCount

        if (useDense) {
            val l = denseL
            val d = denseD
            val x = denseX

            for (i in 0 until n) {
                val rowI = i * n
                var s = rhs[i]

                for (j in 0 until i) {
                    s -= l[rowI + j] * x[j]
                }

                x[i] = s
            }

            for (i in 0 until n) {
                x[i] /= d[i]
            }

            for (i in n - 1 downTo 0) {
                var s = x[i]

                for (k in i + 1 until n) {
                    s -= l[k * n + i] * x[k]
                }

                x[i] = s
            }

            return x
        }

        val sol = workSol
        val pArr = invPerm
        val lPtr = lColPtr
        val lRow = lRowIdx
        val lV = lVal
        val invD = invDiag

        for (k in 0 until n) {
            sol[k] = rhs[pArr[k]]
        }

        for (j in 0 until n) {
            val yj = sol[j]

            if (yj != 0.0) {
                for (p in lPtr[j] until lPtr[j + 1]) {
                    sol[lRow[p]] -= lV[p] * yj
                }
            }
        }

        for (j in 0 until n) {
            sol[j] *= invD[j]
        }

        for (j in n - 1 downTo 0) {
            var xj = sol[j]

            for (p in lPtr[j] until lPtr[j + 1]) {
                xj -= lV[p] * sol[lRow[p]]
            }

            sol[j] = xj
        }

        for (k in 0 until n) {
            rhs[pArr[k]] = sol[k]
        }

        if (wbValid) {
            applyWoodburyCorrection(rhs)
        }

        return rhs
    }

    private fun recoverVoltageSourceCurrents() {
        val dNodes = vsDeltaNodes

        for (i in dNodes.indices) {
            val u = dNodes[i]
            kclAccum[u] = spiceLeakageConductance * nodePotentials[u] - knownNodeCurrents[u]
        }

        val inc = vsIncidentEdges

        for (i in inc.indices) {
            val h = inc[i]
            val p = edgeNodeP[h]
            val nNode = edgeNodeN[h]
            val vp = if (p >= 0) nodePotentials[p] else 0.0
            val vn = if (nNode >= 0) nodePotentials[nNode] else 0.0
            val currentPtoN = edgeCond[h] * (vp - vn)

            if (p >= 0 && vsParentSource[p] >= 0) {
                kclAccum[p] += currentPtoN
            }

            if (nNode >= 0 && vsParentSource[nNode] >= 0) {
                kclAccum[nNode] -= currentPtoN
            }
        }

        val order = vsTreeBfsNodes

        for (i in order.size - 1 downTo 0) {
            val u = order[i]
            val flowFromParent = kclAccum[u]
            val srcIdx = vsParentSource[u]
            vsCurrents[srcIdx] = vsParentSign[u] * flowFromParent
            val par = vsParentNode[u]

            if (par >= 0 && vsParentSource[par] >= 0) {
                kclAccum[par] += flowFromParent
            }
        }
    }

    fun computeDipoleResistance(nodeP: Int, nodeN: Int): Double {
        val sp = if (nodeP >= 0) nodeSuper[nodeP] else -1
        val sn = if (nodeN >= 0) nodeSuper[nodeN] else -1

        if (sp == sn || reducedCount == 0) {
            return 0.0
        }

        if (wbValid) {
            val tmp = wbTmpSol
            Arrays.fill(tmp, 0.0)

            if (sp >= 0) {
                tmp[sp] = 1.0
            }

            if (sn >= 0) {
                tmp[sn] = -1.0
            }

            linearSolveCount++
            val res = solveReducedInPlace(tmp)
            val vp = if (sp >= 0) res[sp] else 0.0
            val vn = if (sn >= 0) res[sn] else 0.0
            return vp - vn
        }

        linearSolveCount++

        if (useDense) {
            val n = reducedCount
            val l = denseL
            val d = denseD
            val x = denseX

            for (i in 0 until n) {
                val bi = (if (i == sp) 1.0 else 0.0) - (if (i == sn) 1.0 else 0.0)
                val rowI = i * n
                var s = bi

                for (j in 0 until i) {
                    s -= l[rowI + j] * x[j]
                }

                x[i] = s
            }

            var acc = 0.0

            for (i in 0 until n) {
                val xi = x[i]
                acc += (xi * xi) / d[i]
            }

            return acc
        }

        val n = reducedCount
        val par = parent
        val lPtr = lColPtr
        val lRow = lRowIdx
        val lV = lVal
        val invD = invDiag
        val y = workY
        val pat = pattern
        val flg = reachFlag

        reachStamp++
        val stamp = reachStamp
        var top = n

        if (sp >= 0) {
            val pp = perm[sp]
            y[pp] = 1.0
            var len = 0
            var j = pp

            while (j != -1 && flg[j] != stamp) {
                pat[len++] = j
                flg[j] = stamp
                j = par[j]
            }

            while (len > 0) {
                pat[--top] = pat[--len]
            }
        }

        if (sn >= 0) {
            val pn = perm[sn]
            y[pn] -= 1.0
            var len = 0
            var j = pn

            while (j != -1 && flg[j] != stamp) {
                pat[len++] = j
                flg[j] = stamp
                j = par[j]
            }

            while (len > 0) {
                pat[--top] = pat[--len]
            }
        }

        var acc = 0.0

        for (idx in top until n) {
            val j = pat[idx]
            val yj = y[j]
            y[j] = 0.0

            if (yj != 0.0) {
                acc += (yj * yj) * invD[j]

                for (p in lPtr[j] until lPtr[j + 1]) {
                    y[lRow[p]] -= lV[p] * yj
                }
            }
        }

        return acc
    }

    fun solveDipoleSensitivity(nodeP: Int, nodeN: Int, outNodeSensitivity: DoubleArray) {
        val sp = if (nodeP >= 0) nodeSuper[nodeP] else -1
        val sn = if (nodeN >= 0) nodeSuper[nodeN] else -1

        if (sp == sn || reducedCount == 0) {
            Arrays.fill(outNodeSensitivity, 0.0)
            return
        }

        linearSolveCount++
        val rhs = workRhs
        Arrays.fill(rhs, 0.0)

        if (sp >= 0) {
            rhs[sp] = 1.0
        }

        if (sn >= 0) {
            rhs[sn] = -1.0
        }

        val sol = solveReducedInPlace(rhs)

        for (u in 0 until nodeCount) {
            val su = nodeSuper[u]
            outNodeSensitivity[u] = if (su >= 0) sol[su] else 0.0
        }
    }

    fun computePortImpedanceBase(
        portNodeP: IntArray,
        portNodeN: IntArray,
        zOut: DoubleArray
    ) {
        val uCount = portNodeP.size

        if (uCount == 0) {
            return
        }

        val n = reducedCount

        if (n == 0) {
            Arrays.fill(zOut, 0, uCount * uCount, 0.0)
            return
        }

        if (useDense) {
            val l = denseL
            val d = denseD

            if (portYVal.size < uCount * n) {
                portYVal = DoubleArray(uCount * n)
            }

            val yAll = portYVal

            for (k in 0 until uCount) {
                val p = portNodeP[k]
                val nNode = portNodeN[k]
                val sp = if (p >= 0) nodeSuper[p] else -1
                val sn = if (nNode >= 0) nodeSuper[nNode] else -1
                val kOff = k * n

                if (sp == sn) {
                    Arrays.fill(yAll, kOff, kOff + n, 0.0)
                    continue
                }

                linearSolveCount++

                for (i in 0 until n) {
                    val bi = (if (i == sp) 1.0 else 0.0) - (if (i == sn) 1.0 else 0.0)
                    val rowI = i * n
                    var s = bi

                    for (j in 0 until i) {
                        s -= l[rowI + j] * yAll[kOff + j]
                    }

                    yAll[kOff + i] = s
                }
            }

            for (i in 0 until uCount) {
                val iOff = i * n

                for (k in i until uCount) {
                    val kOff = k * n
                    var acc = 0.0

                    for (r in 0 until n) {
                        acc += (yAll[iOff + r] * yAll[kOff + r]) / d[r]
                    }

                    zOut[i * uCount + k] = acc
                    zOut[k * uCount + i] = acc
                }
            }

            return
        }

        if (portYPtr.size < uCount + 1) {
            portYPtr = IntArray(uCount + 1)
        }

        val par = parent
        val lPtr = lColPtr
        val lRow = lRowIdx
        val lV = lVal
        val invD = invDiag
        val y = workY
        val pat = pattern
        val flg = reachFlag
        var totalNnz = 0

        for (k in 0 until uCount) {
            portYPtr[k] = totalNnz
            val p = portNodeP[k]
            val nNode = portNodeN[k]
            val sp = if (p >= 0) nodeSuper[p] else -1
            val sn = if (nNode >= 0) nodeSuper[nNode] else -1

            if (sp == sn) {
                continue
            }

            linearSolveCount++
            reachStamp++
            val stamp = reachStamp
            var top = n

            if (sp >= 0) {
                val pp = perm[sp]
                y[pp] = 1.0
                var len = 0
                var j = pp

                while (j != -1 && flg[j] != stamp) {
                    pat[len++] = j
                    flg[j] = stamp
                    j = par[j]
                }

                while (len > 0) {
                    pat[--top] = pat[--len]
                }
            }

            if (sn >= 0) {
                val pn = perm[sn]
                y[pn] -= 1.0
                var len = 0
                var j = pn

                while (j != -1 && flg[j] != stamp) {
                    pat[len++] = j
                    flg[j] = stamp
                    j = par[j]
                }

                while (len > 0) {
                    pat[--top] = pat[--len]
                }
            }

            val needed = totalNnz + (n - top)

            if (portYIdx.size < needed) {
                var newCap = if (portYIdx.size < 32) 64 else portYIdx.size * 2

                if (newCap < needed) {
                    newCap = needed
                }

                portYIdx = portYIdx.copyOf(newCap)
                portYVal = portYVal.copyOf(newCap)
            }

            val pIdx = portYIdx
            val pVal = portYVal

            for (idx in top until n) {
                val j = pat[idx]
                val yj = y[j]
                y[j] = 0.0

                if (yj != 0.0) {
                    pIdx[totalNnz] = j
                    pVal[totalNnz] = yj
                    totalNnz++

                    for (e in lPtr[j] until lPtr[j + 1]) {
                        y[lRow[e]] -= lV[e] * yj
                    }
                }
            }
        }

        portYPtr[uCount] = totalNnz
        val pIdx = portYIdx
        val pVal = portYVal

        for (i in 0 until uCount) {
            val iStart = portYPtr[i]
            val iEnd = portYPtr[i + 1]

            if (iStart == iEnd) {
                for (k in i until uCount) {
                    zOut[i * uCount + k] = 0.0
                    zOut[k * uCount + i] = 0.0
                }

                continue
            }

            for (p in iStart until iEnd) {
                val j = pIdx[p]
                y[j] = pVal[p] * invD[j]
            }

            for (k in i until uCount) {
                val kStart = portYPtr[k]
                val kEnd = portYPtr[k + 1]
                var acc = 0.0

                for (q in kStart until kEnd) {
                    acc += y[pIdx[q]] * pVal[q]
                }

                zOut[i * uCount + k] = acc
                zOut[k * uCount + i] = acc
            }

            for (p in iStart until iEnd) {
                y[pIdx[p]] = 0.0
            }
        }
    }

    fun applyWoodburyToPortImpedance(
        portNodeP: IntArray,
        portNodeN: IntArray,
        zBase: DoubleArray,
        zOut: DoubleArray
    ) {
        val uCount = portNodeP.size
        zBase.copyInto(zOut, 0, 0, uCount * uCount)

        val k = wbActiveCount

        if (!wbValid || k == 0 || reducedCount == 0) {
            return
        }

        if (wbPortProj.size < uCount * k) {
            wbPortProj = DoubleArray(uCount * k)
        }

        val proj = wbPortProj

        for (i in 0 until uCount) {
            val p = portNodeP[i]
            val n = portNodeN[i]
            val sp = if (p >= 0) nodeSuper[p] else -1
            val sn = if (n >= 0) nodeSuper[n] else -1
            val rowOff = i * k

            for (r in 0 until k) {
                val zCol = wbZCols[wbActiveIdx[r]]
                proj[rowOff + r] = (if (sp >= 0) zCol[sp] else 0.0) - (if (sn >= 0) zCol[sn] else 0.0)
            }
        }

        if (k == 1) {
            val invDenom = wbDeltaG[0] / wbLu[0]

            for (i in 0 until uCount) {
                val pi = proj[i] * invDenom
                val rowOff = i * uCount
                zOut[rowOff + i] -= pi * proj[i]

                for (j in i + 1 until uCount) {
                    val delta = pi * proj[j]
                    zOut[rowOff + j] -= delta
                    zOut[j * uCount + i] -= delta
                }
            }

            return
        }

        if (wbPortQ.size < uCount * k) {
            wbPortQ = DoubleArray(uCount * k)
        }

        val qMat = wbPortQ

        for (j in 0 until uCount) {
            val jOff = j * k

            for (r in 0 until k) {
                wbVec[r] = wbDeltaG[r] * proj[jOff + r]
            }

            solveWoodburySmallSystem(k)

            for (r in 0 until k) {
                qMat[jOff + r] = wbCorr[r]
            }
        }

        for (i in 0 until uCount) {
            val iOff = i * k
            val rowOff = i * uCount
            var diagAcc = 0.0

            for (r in 0 until k) {
                diagAcc += proj[iOff + r] * qMat[iOff + r]
            }

            zOut[rowOff + i] -= diagAcc

            for (j in i + 1 until uCount) {
                val jOff = j * k
                var acc = 0.0

                for (r in 0 until k) {
                    acc += proj[iOff + r] * qMat[jOff + r]
                }

                val updated = zOut[rowOff + j] - acc
                zOut[rowOff + j] = updated
                zOut[j * uCount + i] = updated
            }
        }
    }
}
