// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 MAIGUS

package com.ayneha.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat

/**
 * Barre de l'aide à la saisie, au-dessus des touches : pendant la frappe en AYNEHA, elle montre
 * jusqu'à 3 mots AYNEHA proposés. Le meilleur est au milieu (en orange), le 2e à droite, le 3e à
 * gauche (sens de lecture de AYNEHA). Sans mot proposé, la barre reste vide.
 * Les anciens raccourcis (réglages, symboles, chiffres, lettres) sont retirés : les touches du
 * clavier donnent déjà accès à chaque page, et les réglages s'ouvrent depuis l'application.
 */
class AynehaToolbarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var hapticEnabled: Boolean = true

    /** Mots proposés (au plus 3). Liste vide = barre vide. */
    var suggestions: List<MotPropose> = emptyList()
        set(value) { if (field != value) { field = value; invalidate() } }
    var onSuggestion: ((MotPropose) -> Unit)? = null
    /** Appui long sur un mot proposé du dictionnaire personnel : le retirer. */
    var onSuggestionLongue: ((MotPropose) -> Unit)? = null
    private var debutAppui = 0L

    init {
        layoutDirection = View.LAYOUT_DIRECTION_LTR
    }

    private val typeface: Typeface? = ResourcesCompat.getFont(context, R.font.ayneha_pro)

    private val motPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = this@AynehaToolbarView.typeface
        textAlign = Paint.Align.CENTER
        color = ContextCompat.getColor(context, R.color.text_primary)
    }
    private val separateurPaint = Paint().apply {
        color = ContextCompat.getColor(context, R.color.border_color)
        strokeWidth = dp(1f)
    }
    private val accent = ContextCompat.getColor(context, R.color.accent_color)
    private val textePrincipal = ContextCompat.getColor(context, R.color.text_primary)

    /** Case de la barre (sur 3) où va la proposition n° [rang] : milieu, droite, gauche. */
    private fun caseSuggestion(rang: Int): RectF {
        val l = width / 3f
        val col = when (rang) { 0 -> 1; 1 -> 2; else -> 0 }
        return RectF(col * l, 0f, (col + 1) * l, height.toFloat())
    }

    private fun drawSuggestions(canvas: Canvas) {
        val l = width / 3f
        canvas.drawLine(l, height * 0.2f, l, height * 0.8f, separateurPaint)
        canvas.drawLine(2 * l, height * 0.2f, 2 * l, height * 0.8f, separateurPaint)
        suggestions.forEachIndexed { rang, p ->
            val r = caseSuggestion(rang)
            // AYNEHA s'écrit de droite à gauche : on dessine les lettres dans l'ordre visuel.
            val visuel = StringBuilder(p.mot).reverse().toString()
            motPaint.textSize = dp(24f)
            val maxW = r.width() - dp(10f)
            while (motPaint.measureText(visuel) > maxW && motPaint.textSize > dp(12f)) motPaint.textSize -= dp(1f)
            motPaint.color = if (rang == 0) accent else textePrincipal
            val fm = motPaint.fontMetrics
            canvas.drawText(visuel, r.centerX(), r.centerY() - (fm.ascent + fm.descent) / 2f, motPaint)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (suggestions.isNotEmpty()) drawSuggestions(canvas)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) debutAppui = event.eventTime
        if (event.actionMasked == MotionEvent.ACTION_UP && suggestions.isNotEmpty()) {
            val rang = suggestions.indices.firstOrNull { caseSuggestion(it).contains(event.x, event.y) }
            if (rang != null) {
                val p = suggestions[rang]
                if (hapticEnabled) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                if (event.eventTime - debutAppui >= APPUI_LONG_MS && p.perso) onSuggestionLongue?.invoke(p)
                else onSuggestion?.invoke(p)
            }
            return true
        }
        return true
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    private companion object { const val APPUI_LONG_MS = 500L }
}
