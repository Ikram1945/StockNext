package com.ikram.myapp

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View

/**
 * Grafik garis harga saham, digambar manual dengan Canvas —
 * TANPA library grafik apa pun (MPAndroidChart dan kawan-
 * kawannya tidak bisa dipasang di perakit APK pengguna, jadi
 * grafik ini murni View bawaan Android: garis + isian tembus
 * pandang + titik harga terakhir + label tertinggi/terendah).
 * Warna mengikuti arah harian: hijau naik, merah turun.
 */
class GrafikHargaView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    /** Deretan harga (lama -> baru) yang digambar. */
    var data: List<Int> = emptyList()
        set(value) {
            field = value
            invalidate()
        }

    /** true = garis hijau, false = merah. */
    var naik: Boolean = true
        set(value) {
            field = value
            invalidate()
        }

    private val kerapatan get() = resources.displayMetrics.density

    private val catGaris = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val catIsi = Paint().apply { style = Paint.Style.FILL }
    private val catGrid = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
        color = Color.parseColor("#1B2C52")
    }
    private val catLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#8A94A6")
    }
    private val catTitik = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w == 0f || h == 0f) return
        val d = kerapatan
        catGaris.strokeWidth = 2f * d
        catLabel.textSize = 10f * d

        val warna = if (naik) Color.parseColor("#16C784")
        else Color.parseColor("#EA3943")
        catGaris.color = warna
        catTitik.color = warna
        catIsi.color = Color.argb(
            46, Color.red(warna), Color.green(warna), Color.blue(warna)
        )

        val seri = if (data.size >= 2) data else listOf(0, 0)
        var lo = seri.min()
        var hi = seri.max()
        if (hi - lo < 5) {
            hi += 3
            lo = maxOf(0, lo - 2)
        }
        val rentang = (hi - lo).toFloat()
        val padAtas = 6f * d
        val padBawah = 14f * d
        val tinggiPlot = h - padAtas - padBawah
        fun y(v: Int): Float = padAtas + (hi - v) / rentang * tinggiPlot

        // Garis bantu mendatar + label harga tertinggi/terendah.
        for (f in listOf(0f, 0.5f, 1f)) {
            val yy = padAtas + f * tinggiPlot
            canvas.drawLine(0f, yy, w, yy, catGrid)
        }
        canvas.drawText(hi.toString(), 4f * d, padAtas + catLabel.textSize, catLabel)
        canvas.drawText(lo.toString(), 4f * d, h - 4f * d, catLabel)

        if (data.size < 2) return
        val langkahX = w / (seri.size - 1)
        val jalur = Path()
        seri.forEachIndexed { i, v ->
            val x = i * langkahX
            if (i == 0) jalur.moveTo(x, y(v)) else jalur.lineTo(x, y(v))
        }
        val jalurIsi = Path(jalur)
        jalurIsi.lineTo(w, h - padBawah)
        jalurIsi.lineTo(0f, h - padBawah)
        jalurIsi.close()
        canvas.drawPath(jalurIsi, catIsi)
        canvas.drawPath(jalur, catGaris)
        canvas.drawCircle(
            (seri.size - 1) * langkahX, y(seri.last()), 3f * d, catTitik
        )
    }
}
