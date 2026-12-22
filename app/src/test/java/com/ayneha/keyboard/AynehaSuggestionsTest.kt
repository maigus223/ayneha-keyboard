// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 MAIGUS

package com.ayneha.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** Aide à la saisie : mot en cours, mots proposés (AYNEHA seulement), dictionnaire personnel. */
class AynehaSuggestionsTest {

    private fun cp(vararg c: Int) = String(c.flatMap { Character.toChars(it).toList() }.toCharArray())
    private val h = 0x10FF9A; private val an = 0x10FFA2; private val d = 0x10FF8B; private val u = 0x10FFA0
    private val lune = cp(h, an, d, u)          // hãdu
    private val ha = cp(h, an)

    @Before fun charger() {
        AynehaSuggestions.chargerLignes(File("src/main/assets/ayneha_mots.tsv").readLines(Charsets.UTF_8))
    }

    @Test fun motEnCoursLitLesLettresEnveloppees() {
        val (mot, unites) = AynehaSuggestions.motEnCours("bonjour " + AynehaSuggestions.envelopper(ha))
        assertEquals(ha, mot)
        assertEquals(8, unites) // 2 lettres x (RLO + 2 unités + PDF)
    }

    @Test fun motEnCoursVideApresUneEspace() {
        val (mot, unites) = AynehaSuggestions.motEnCours(AynehaSuggestions.envelopper(cp(h)) + " ")
        assertEquals("", mot); assertEquals(0, unites)
    }

    @Test fun proposeDesMotsDuDictionnaire() {
        val p = AynehaSuggestions.proposer(ha)
        assertTrue(p.size in 1..3)
        assertTrue(p.all { it.mot.startsWith(ha) && !it.perso })
        assertEquals(lune, AynehaSuggestions.proposer(lune).first().mot)
    }

    @Test fun leDictionnairePersonnelPasseEnPremier() {
        val nouveau = cp(h, an, d, d, an)         // un mot qui n'est pas dans le dictionnaire
        AynehaSuggestions.apprendre(nouveau)
        val p = AynehaSuggestions.proposer(ha)
        // Le mot exact tapé (s'il existe) reste en tête, puis le mot personnel avant ceux du dictionnaire.
        val sansExact = p.filter { it.mot != ha }
        assertEquals(nouveau, sansExact.first().mot)
        assertTrue(sansExact.first().perso)
        assertEquals(1, AynehaSuggestions.nombrePerso())
        assertTrue(AynehaSuggestions.oublier(nouveau))
        assertFalse(AynehaSuggestions.proposer(ha).any { it.mot == nouveau })
    }

    @Test fun neRetientPasLesMotsTropCourtsNiLesAutresSignes() {
        AynehaSuggestions.apprendre(cp(h))
        AynehaSuggestions.apprendre("ab")
        assertEquals(0, AynehaSuggestions.nombrePerso())
        AynehaSuggestions.apprendre(ha); AynehaSuggestions.effacerPerso()
        assertEquals(0, AynehaSuggestions.nombrePerso())
    }

    @Test fun finDeMot() {
        assertTrue(AynehaSuggestions.continueLeMot(AynehaSuggestions.envelopper(cp(h))))
        assertFalse(AynehaSuggestions.continueLeMot(" "))
        assertFalse(AynehaSuggestions.continueLeMot("."))
    }

    @Test fun rienSansDebut() {
        assertEquals(emptyList<MotPropose>(), AynehaSuggestions.proposer(""))
    }
}
