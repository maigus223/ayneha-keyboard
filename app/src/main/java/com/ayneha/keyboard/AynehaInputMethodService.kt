// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 MAIGUS

package com.ayneha.keyboard

import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.core.content.ContextCompat

class AynehaInputMethodService : InputMethodService(), KeyboardActionListener {

    private lateinit var keyboardView: AynehaKeyboardView
    private lateinit var toolbarView: AynehaToolbarView
    private var config: KeyboardConfig? = null
    /** Aide à la saisie coupée dans les champs de mot de passe. */
    private var aideActive = true

    companion object {
        private const val TOOLBAR_HEIGHT_DP = 40f
        private const val KEYBOARD_HEIGHT_DP = 280f
        /** Unités UTF-16 lues avant le curseur pour trouver le mot en cours (40 lettres AYNEHA). */
        private const val MOT_MAX_UNITES = 160
    }

    override fun onCreateInputView(): View {
        config = KeyboardConfigLoader.load(this)
        AynehaSuggestions.charger(this)

        val prefs = getSharedPreferences(AynehaPrefs.PREFS_NAME, MODE_PRIVATE)
        val haptic = prefs.getBoolean(AynehaPrefs.KEY_HAPTIC, true)

        keyboardView = AynehaKeyboardView(this).apply {
            actionListener = this@AynehaInputMethodService
            hapticEnabled = haptic
        }

        toolbarView = AynehaToolbarView(this).apply {
            hapticEnabled = haptic
            onSuggestion = { choisirMot(it) }
            onSuggestionLongue = { AynehaSuggestions.oublier(it.mot); majSuggestions() }
        }

        // The keyboard draws its own manual right-to-left key placement (see
        // AynehaKeyboardView.layoutCurrentRows); pin this container to LTR so the system
        // never applies its own RTL mirroring on top of ours (which would undo it) when the
        // host app or device locale is itself RTL.
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setBackgroundColor(ContextCompat.getColor(this@AynehaInputMethodService, R.color.keyboard_bg))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(TOOLBAR_HEIGHT_DP + KEYBOARD_HEIGHT_DP).toInt()
            )
            addView(toolbarView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(TOOLBAR_HEIGHT_DP).toInt()))
            addView(keyboardView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(KEYBOARD_HEIGHT_DP).toInt()))
        }

        config?.let { keyboardView.setConfig(it, "alphabet") }
        return container
    }

    override fun onStartInputView(info: android.view.inputmethod.EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        // Always resume on the alphabet page when a new field is focused.
        keyboardView.switchToView("alphabet")
        val variation = (info?.inputType ?: 0) and android.text.InputType.TYPE_MASK_VARIATION
        aideActive = variation != android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD &&
            variation != android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD &&
            variation != android.text.InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD &&
            variation != android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        majSuggestions()
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        majSuggestions()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        if (::toolbarView.isInitialized) toolbarView.suggestions = emptyList()
    }

    // -----------------------------------------------------------------
    // Aide à la saisie
    // -----------------------------------------------------------------

    /** Met à jour les mots proposés d'après le mot AYNEHA juste avant le curseur (curseur déplacé, nouveau champ). */
    private fun majSuggestions() {
        if (!::toolbarView.isInitialized) return
        val ic = currentInputConnection
        if (!aideActive || ic == null || !ic.getSelectedText(0).isNullOrEmpty()) {
            toolbarView.suggestions = emptyList(); return
        }
        val avant = ic.getTextBeforeCursor(MOT_MAX_UNITES, 0) ?: ""
        afficherPour(AynehaSuggestions.motEnCours(avant).first)
    }

    /** Montre les mots qui commencent par [mot] (barre vide si [mot] est vide). */
    private fun afficherPour(mot: String) {
        if (!::toolbarView.isInitialized) return
        toolbarView.suggestions = if (aideActive) AynehaSuggestions.proposer(mot) else emptyList()
    }

    /**
     * Texte avant le curseur lu AVANT une modification. Certains champs (ex. ceux de Jetpack Compose,
     * comme dans AYNEHA Carnet) ne montrent la lettre tout juste écrite qu'un peu plus tard : on calcule
     * donc le mot en cours à partir du texte d'avant + ce que le clavier écrit, sans attendre le champ.
     */
    private fun texteAvant(): String =
        currentInputConnection?.getTextBeforeCursor(MOT_MAX_UNITES, 0)?.toString() ?: ""

    /** Remplace le mot en cours par le mot choisi, suivi d'une espace. */
    private fun choisirMot(p: MotPropose) {
        val ic = currentInputConnection ?: return
        val avant = ic.getTextBeforeCursor(MOT_MAX_UNITES, 0) ?: ""
        val (_, unites) = AynehaSuggestions.motEnCours(avant)
        ic.beginBatchEdit()
        if (unites > 0) ic.deleteSurroundingText(unites, 0)
        ic.commitText(AynehaSuggestions.envelopper(p.mot) + " ", 1)
        ic.endBatchEdit()
        if (aideActive) AynehaSuggestions.apprendre(p.mot)
        toolbarView.suggestions = emptyList()
    }

    // Android's default IME behaviour switches to a full-screen "extract view" for certain
    // fields/orientations (landscape, some search bars…), which is exactly the "le clavier
    // prend tout l'écran" bug: force it off so the keyboard always stays a fixed-height bar
    // pinned at the bottom, in every host app.
    override fun onEvaluateFullscreenMode(): Boolean = false

    // -----------------------------------------------------------------
    // KeyboardActionListener
    // -----------------------------------------------------------------

    override fun onText(text: String) {
        val avant = texteAvant()
        val lettre = AynehaSuggestions.continueLeMot(text)
        // Fin d'un mot (espace, ponctuation...) : le mot AYNEHA qui vient d'être tapé va au dictionnaire personnel.
        if (!lettre && aideActive) AynehaSuggestions.apprendre(AynehaSuggestions.motEnCours(avant).first)
        currentInputConnection?.commitText(text, 1)
        afficherPour(if (lettre) AynehaSuggestions.motEnCours(avant + text).first else "")
    }

    override fun onAction(action: String) {
        val ic = currentInputConnection ?: return
        val avant = texteAvant()
        when (action) {
            "backspace" -> {
                // Delete one character before the cursor. For AYNEHA glyphs this is the
                // RLO-glyph-PDF wrapper (see wrapRtl/AynehaKeyboardEditing) — deleting all
                // 3 or 4 code units together (4 for plane-16 AYNEHA glyphs) keeps backspace behaving like a single erase, the
                // same principle used for Arabic/N'Ko input and erasing.
                val selected = ic.getSelectedText(0)
                if (!selected.isNullOrEmpty()) {
                    ic.commitText("", 1)
                    majSuggestions()
                } else {
                    val before = ic.getTextBeforeCursor(AynehaKeyboardEditing.MAX_WRAPPER_UNITS, 0) ?: ""
                    val n = AynehaKeyboardEditing.backspaceLength(before)
                    ic.deleteSurroundingText(n, 0)
                    // Mot en cours après l'effacement, calculé sur le texte d'avant (voir texteAvant).
                    afficherPour(AynehaSuggestions.motEnCours(avant.dropLast(n.coerceAtMost(avant.length))).first)
                }
            }
            "enter" -> {
                if (aideActive) AynehaSuggestions.apprendre(AynehaSuggestions.motEnCours(avant).first)
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
                afficherPour("")
            }
        }
    }


    override fun onSwitchView(targetView: String) {
        // AynehaKeyboardView already swapped its own displayed layout; nothing else to do
        // unless we later want per-view haptics/analytics.
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density
}
