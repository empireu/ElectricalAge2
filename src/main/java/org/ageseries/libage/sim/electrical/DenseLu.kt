package org.ageseries.libage.sim.electrical

import kotlin.math.abs

internal class DenseLu(val size: Int) {
    private val lu = DoubleArray(size * size)
    private val pivot = IntArray(size)
    private val colBuf = DoubleArray(size)

    fun solve(matrix: DoubleArray, rhs: DoubleArray, out: DoubleArray): Boolean {
        val n = size

        if (n == 1) {
            val a0 = matrix[0]

            if (abs(a0) < 1e-18 || !a0.isFinite()) {
                return false
            }

            val value = rhs[0] / a0

            if (!value.isFinite()) {
                return false
            }

            out[0] = value
            return true
        }

        if (n == 2) {
            val a = matrix[0]
            val b = matrix[1]
            val c = matrix[2]
            val d = matrix[3]
            val det = a * d - b * c

            if (abs(det) < 1e-18 || !det.isFinite()) {
                return false
            }

            val invDet = 1.0 / det
            val x0 = (d * rhs[0] - b * rhs[1]) * invDet
            val x1 = (-c * rhs[0] + a * rhs[1]) * invDet

            if (!x0.isFinite() || !x1.isFinite()) {
                return false
            }

            out[0] = x0
            out[1] = x1
            return true
        }

        return solveGeneral(matrix, rhs, out)
    }

    private fun solveGeneral(matrix: DoubleArray, rhs: DoubleArray, out: DoubleArray): Boolean {
        val n = size
        val luArr = lu
        val piv = pivot
        val buf = colBuf
        System.arraycopy(matrix, 0, luArr, 0, n * n)

        for (i in 0 until n) {
            piv[i] = i
        }

        for (k in 0 until n) {
            var maxRow = k
            var maxVal = abs(luArr[k * n + k])

            for (i in k + 1 until n) {
                val value = abs(luArr[i * n + k])

                if (value > maxVal) {
                    maxVal = value
                    maxRow = i
                }
            }

            if (maxVal < 1e-18 || !maxVal.isFinite()) {
                return false
            }

            if (maxRow != k) {
                val tmpPivot = piv[k]
                piv[k] = piv[maxRow]
                piv[maxRow] = tmpPivot
                val rowK = k * n
                val rowM = maxRow * n

                for (j in 0 until n) {
                    val tmp = luArr[rowK + j]
                    luArr[rowK + j] = luArr[rowM + j]
                    luArr[rowM + j] = tmp
                }
            }

            val rowK = k * n
            val invDiag = 1.0 / luArr[rowK + k]

            for (i in k + 1 until n) {
                val rowI = i * n
                val mult = luArr[rowI + k] * invDiag
                luArr[rowI + k] = mult

                if (mult != 0.0) {
                    for (j in k + 1 until n) {
                        luArr[rowI + j] -= mult * luArr[rowK + j]
                    }
                }
            }
        }

        for (i in 0 until n) {
            buf[i] = rhs[piv[i]]
        }

        for (i in 0 until n) {
            val rowI = i * n
            var sum = buf[i]

            for (j in 0 until i) {
                sum -= luArr[rowI + j] * buf[j]
            }

            buf[i] = sum
        }

        for (i in n - 1 downTo 0) {
            val rowI = i * n
            var sum = buf[i]

            for (j in i + 1 until n) {
                sum -= luArr[rowI + j] * buf[j]
            }

            val value = sum / luArr[rowI + i]

            if (!value.isFinite()) {
                return false
            }

            buf[i] = value
        }

        System.arraycopy(buf, 0, out, 0, n)
        return true
    }
}
