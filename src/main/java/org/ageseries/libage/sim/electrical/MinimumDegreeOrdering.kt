package org.ageseries.libage.sim.electrical

internal object MinimumDegreeOrdering {
    fun compute(
        nodeCount: Int,
        adjPtr: IntArray,
        adjIdx: IntArray
    ): IntArray {
        val perm = IntArray(nodeCount)

        if (nodeCount <= 2) {
            for (i in 0 until nodeCount) {
                perm[i] = i
            }

            return perm
        }

        val n = nodeCount
        val nnz = adjPtr[n]

        var iwCap = maxOf(nnz + n * 2 + 64, 256)
        var iw = IntArray(iwCap)
        val pe = IntArray(n)
        val len = IntArray(n)
        val elen = IntArray(n)

        val nv = IntArray(n) { 1 }
        val degree = IntArray(n)
        val elemWeight = IntArray(n)
        val w = IntArray(n)

        val head = IntArray(n) { -1 }
        val prev = IntArray(n) { -1 }
        val next = IntArray(n) { -1 }
        val inQueue = BooleanArray(n)

        val absorbHead = IntArray(n) { -1 }
        val absorbNext = IntArray(n) { -1 }
        val elimOrder = IntArray(n)
        var elimPrincipals = 0

        val varMark = IntArray(n)
        var varStamp = 0
        val elemMark = IntArray(n)
        var elemStamp = 0
        val inLpMark = IntArray(n)
        var lpStamp = 0
        val eqMark = IntArray(n)
        var eqStamp = 0

        val lpBuf = IntArray(n)
        val tmpList = IntArray(n)
        val hashHead = IntArray(n) { -1 }
        val hashNext = IntArray(n) { -1 }
        val touchedBuckets = IntArray(n)

        fun bucketInsert(node: Int, d: Int) {
            val clamped = if (d >= n) n - 1 else if (d < 0) 0 else d
            val oldHead = head[clamped]
            prev[node] = -1
            next[node] = oldHead

            if (oldHead != -1) {
                prev[oldHead] = node
            }

            head[clamped] = node
            inQueue[node] = true
        }

        fun bucketRemove(node: Int, d: Int) {
            val clamped = if (d >= n) n - 1 else if (d < 0) 0 else d
            val p = prev[node]
            val nx = next[node]

            if (p != -1) {
                next[p] = nx
            }
            else {
                head[clamped] = nx
            }

            if (nx != -1) {
                prev[nx] = p
            }

            prev[node] = -1
            next[node] = -1
            inQueue[node] = false
        }

        var iwFree = 0
        var minDeg = n

        for (u in 0 until n) {
            val start = adjPtr[u]
            val d = adjPtr[u + 1] - start
            pe[u] = iwFree
            len[u] = d
            elen[u] = 0
            degree[u] = d

            for (k in 0 until d) {
                iw[iwFree++] = adjIdx[start + k]
            }

            bucketInsert(u, d)

            if (d < minDeg) {
                minDeg = d
            }
        }

        fun ensureIwSpace(needed: Int) {
            if (iwFree + needed <= iw.size) {
                return
            }

            var totalLive = 0

            for (u in 0 until n) {
                if (nv[u] > 0 || nv[u] == -1) {
                    totalLive += len[u]
                }
            }

            val targetCap = if (totalLive + needed > (iw.size * 3) / 4) {
                maxOf(iw.size * 2, totalLive + needed + n)
            }
            else {
                iw.size
            }

            val newIw = IntArray(targetCap)
            var dst = 0

            for (u in 0 until n) {
                if (nv[u] > 0 || nv[u] == -1) {
                    val src = pe[u]
                    val l = len[u]
                    System.arraycopy(iw, src, newIw, dst, l)
                    pe[u] = dst
                    dst += l
                }
            }

            iw = newIw
            iwFree = dst
        }

        var elimCount = 0

        while (elimCount < n) {
            while (minDeg < n && head[minDeg] == -1) {
                minDeg++
            }

            if (minDeg >= n) {
                break
            }

            val p = head[minDeg]
            val nvP = nv[p]
            bucketRemove(p, degree[p])
            elimOrder[elimPrincipals++] = p
            elimCount += nvP

            val pStart = pe[p]
            val pEnd = pStart + len[p]
            val pElen = elen[p]

            if (len[p] == 0) {
                nv[p] = -2
                len[p] = 0
                continue
            }

            if (nvP == 1 && pElen == 0 && len[p] == 1) {
                val v = iw[pStart]

                if (nv[v] > 0) {
                    val vVarStart = pe[v] + elen[v]
                    val vEnd = pe[v] + len[v]
                    var found = false

                    for (q in vVarStart until vEnd) {
                        if (iw[q] == p) {
                            iw[q] = iw[vEnd - 1]
                            len[v]--
                            found = true
                            break
                        }
                    }

                    if (found) {
                        nv[p] = -2
                        len[p] = 0

                        if (inQueue[v]) {
                            bucketRemove(v, degree[v])
                        }

                        val newDeg = if (degree[v] > 0) degree[v] - 1 else 0
                        degree[v] = newDeg
                        bucketInsert(v, newDeg)

                        if (newDeg < minDeg) {
                            minDeg = newDeg
                        }

                        continue
                    }
                }
            }

            varStamp++
            val vStamp = varStamp
            varMark[p] = vStamp
            var lpLen = 0
            var lpWeight = 0

            for (idx in pStart until pStart + pElen) {
                val e = iw[idx]

                if (nv[e] == -1) {
                    val eStart = pe[e]
                    val eEnd = eStart + len[e]

                    for (q in eStart until eEnd) {
                        val v = iw[q]

                        if (nv[v] > 0 && varMark[v] != vStamp) {
                            varMark[v] = vStamp
                            lpBuf[lpLen++] = v
                            lpWeight += nv[v]
                        }
                    }

                    nv[e] = -2
                    len[e] = 0
                }
            }

            for (idx in pStart + pElen until pEnd) {
                val v = iw[idx]

                if (nv[v] > 0 && varMark[v] != vStamp) {
                    varMark[v] = vStamp
                    lpBuf[lpLen++] = v
                    lpWeight += nv[v]
                }
            }

            if (lpLen == 0) {
                nv[p] = -2
                len[p] = 0
                continue
            }

            lpStamp++
            val curLpStamp = lpStamp

            for (k in 0 until lpLen) {
                val v = lpBuf[k]
                inLpMark[v] = curLpStamp

                if (inQueue[v]) {
                    bucketRemove(v, degree[v])
                }
            }

            ensureIwSpace(lpLen)
            nv[p] = -1
            pe[p] = iwFree
            len[p] = lpLen
            elen[p] = 0
            elemWeight[p] = lpWeight

            for (k in 0 until lpLen) {
                iw[iwFree++] = lpBuf[k]
            }

            elemStamp++
            val eStamp = elemStamp

            for (k in 0 until lpLen) {
                val i = lpBuf[k]
                val nvI = nv[i]
                val iStart = pe[i]
                val iElen = elen[i]
                var dstE = iStart

                for (q in iStart until iStart + iElen) {
                    val e = iw[q]

                    if (nv[e] == -1) {
                        iw[dstE++] = e

                        if (elemMark[e] != eStamp) {
                            elemMark[e] = eStamp
                            w[e] = elemWeight[e]
                        }

                        w[e] -= nvI
                    }
                }

                val newElen = dstE - iStart
                val oldVarStart = iStart + iElen
                val varCount = len[i] - iElen

                if (newElen < iElen && varCount > 0) {
                    System.arraycopy(iw, oldVarStart, iw, dstE, varCount)
                }

                elen[i] = newElen
                len[i] = newElen + varCount
            }

            for (k in 0 until lpLen) {
                val i = lpBuf[k]
                val iStart = pe[i]
                val iElen = elen[i]

                for (q in iStart until iStart + iElen) {
                    val e = iw[q]

                    if (nv[e] == -1 && elemMark[e] == eStamp && w[e] <= 0) {
                        nv[e] = -2
                        len[e] = 0
                    }
                }
            }

            var touchedCount = 0
            val maxPossibleDeg = n - elimCount

            for (k in 0 until lpLen) {
                val i = lpBuf[k]
                val nvI = nv[i]
                val iStart = pe[i]
                val iElen = elen[i]
                val iEnd = iStart + len[i]

                var outE = 0
                var extElemDeg = 0
                var hash = 0

                for (q in iStart until iStart + iElen) {
                    val e = iw[q]

                    if (nv[e] == -1) {
                        tmpList[outE++] = e
                        extElemDeg += w[e]
                        hash += e
                    }
                }

                tmpList[outE++] = p
                hash += p

                var outTotal = outE
                var extVarDeg = 0

                for (q in iStart + iElen until iEnd) {
                    val v = iw[q]

                    if (nv[v] > 0 && inLpMark[v] != curLpStamp) {
                        tmpList[outTotal++] = v
                        extVarDeg += nv[v]
                        hash += v
                    }
                }

                if (outTotal > len[i]) {
                    ensureIwSpace(outTotal)
                    pe[i] = iwFree
                    System.arraycopy(tmpList, 0, iw, iwFree, outTotal)
                    iwFree += outTotal
                }
                else {
                    System.arraycopy(tmpList, 0, iw, iStart, outTotal)
                }

                elen[i] = outE
                len[i] = outTotal

                val lpMinusI = lpWeight - nvI
                var dApprox = extVarDeg + lpMinusI + extElemDeg
                val dPrevBound = degree[i] + lpMinusI

                if (dPrevBound < dApprox) {
                    dApprox = dPrevBound
                }

                val dMax = maxPossibleDeg - nvI

                if (dMax < dApprox) {
                    dApprox = dMax
                }

                if (dApprox < 0) {
                    dApprox = 0
                }

                degree[i] = dApprox

                var bucket = hash % n

                if (bucket < 0) {
                    bucket += n
                }

                if (hashHead[bucket] == -1) {
                    touchedBuckets[touchedCount++] = bucket
                }

                hashNext[i] = hashHead[bucket]
                hashHead[bucket] = i
            }

            for (t in 0 until touchedCount) {
                val bucket = touchedBuckets[t]
                var i = hashHead[bucket]

                while (i != -1) {
                    if (nv[i] > 0) {
                        val iStart = pe[i]
                        val iElen = elen[i]
                        val iLen = len[i]
                        var prevJ = i
                        var j = hashNext[i]

                        if (j != -1) {
                            eqStamp++
                            val curEq = eqStamp

                            for (q in iStart until iStart + iLen) {
                                eqMark[iw[q]] = curEq
                            }

                            while (j != -1) {
                                val nextJ = hashNext[j]

                                if (nv[j] > 0 && elen[j] == iElen && len[j] == iLen) {
                                    val jStart = pe[j]
                                    var same = true

                                    for (q in jStart until jStart + iLen) {
                                        if (eqMark[iw[q]] != curEq) {
                                            same = false
                                            break
                                        }
                                    }

                                    if (same) {
                                        val nvJ = nv[j]
                                        nv[i] += nvJ
                                        nv[j] = 0
                                        len[j] = 0
                                        degree[i] = maxOf(0, degree[i] - nvJ)

                                        val jChildren = absorbHead[j]

                                        if (jChildren != -1) {
                                            var tail = jChildren

                                            while (absorbNext[tail] != -1) {
                                                tail = absorbNext[tail]
                                            }

                                            absorbNext[tail] = absorbHead[i]
                                            absorbHead[i] = jChildren
                                            absorbHead[j] = -1
                                        }

                                        absorbNext[j] = absorbHead[i]
                                        absorbHead[i] = j
                                        hashNext[prevJ] = nextJ
                                        j = nextJ
                                        continue
                                    }
                                }

                                prevJ = j
                                j = nextJ
                            }
                        }
                    }

                    i = hashNext[i]
                }

                hashHead[bucket] = -1
            }

            var dstLp = pe[p]

            for (k in 0 until lpLen) {
                val i = lpBuf[k]

                if (nv[i] > 0) {
                    iw[dstLp++] = i
                    val di = degree[i]
                    bucketInsert(i, di)

                    if (di < minDeg) {
                        minDeg = di
                    }
                }
            }

            len[p] = dstLp - pe[p]
        }

        var pos = 0

        for (k in 0 until elimPrincipals) {
            val p = elimOrder[k]
            perm[p] = pos++
            var child = absorbHead[p]

            while (child != -1) {
                perm[child] = pos++
                child = absorbNext[child]
            }
        }

        return perm
    }
}
