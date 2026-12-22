// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 MAIGUS

package com.ayneha.keyboard

import android.content.Context
import java.io.File

/** Un mot proposé par l'aide à la saisie (ordre logique). [perso] : il vient du dictionnaire personnel. */
data class MotPropose(val mot: String, val perso: Boolean = false)

/**
 * Aide à la saisie : propose des mots AYNEHA qui commencent par le mot en cours de frappe.
 * Les propositions sont seulement en AYNEHA : on apprend et on retient les mots en AYNEHA.
 *
 * Deux sources de mots :
 *  - le dictionnaire du clavier, assets/ayneha_mots.tsv (mêmes mots que AYNEHA Dico, ayneha.org) ;
 *  - le dictionnaire personnel : les mots AYNEHA que la personne tape elle-même s'y ajoutent tout
 *    seuls, et ceux qu'elle utilise le plus passent en premier. Il est gardé dans un fichier privé
 *    du téléphone (mots_perso.tsv), jamais envoyé. Appui long sur un mot proposé : il en est retiré.
 *    Réglages : « Effacer mon dictionnaire ».
 */
object AynehaSuggestions {

    private const val PREMIERE_LETTRE = 0x10FF7C
    private const val DERNIERE_LETTRE = 0x10FFDB
    private const val FICHIER_PERSO = "mots_perso.tsv"
    /** Nombre maximal de mots gardés dans le dictionnaire personnel. */
    private const val PERSO_MAX = 5000

    private class Entree(val mot: String, val entier: Boolean) {
        val taille = mot.codePointCount(0, mot.length)
    }

    @Volatile private var entrees: List<Entree> = emptyList()
    private val dicoMots = HashSet<String>()
    /** Dictionnaire personnel : mot -> nombre d'utilisations. */
    private val perso = LinkedHashMap<String, Int>()
    private var fichierPerso: File? = null

    /** Charge le dictionnaire du clavier et le dictionnaire personnel (une seule fois). */
    fun charger(context: Context) {
        if (entrees.isEmpty()) {
            entrees = try {
                context.assets.open("ayneha_mots.tsv").bufferedReader(Charsets.UTF_8).useLines { lire(it.toList()) }
            } catch (e: Exception) {
                emptyList()
            }
            dicoMots.clear(); entrees.forEach { dicoMots.add(it.mot) }
        }
        if (fichierPerso == null) {
            val f = File(context.filesDir, FICHIER_PERSO)
            fichierPerso = f
            synchronized(perso) {
                perso.clear()
                if (f.exists()) try {
                    f.readLines(Charsets.UTF_8).forEach { l ->
                        val c = l.split('\t')
                        if (c[0].isNotEmpty()) perso[c[0]] = c.getOrNull(1)?.toIntOrNull() ?: 1
                    }
                } catch (e: Exception) { /* fichier illisible : on repart de zéro */ }
            }
        }
    }

    /** Pour les tests : charge le dictionnaire du clavier à partir de lignes déjà lues, sans fichier personnel. */
    internal fun chargerLignes(lignes: List<String>) {
        entrees = lire(lignes)
        dicoMots.clear(); entrees.forEach { dicoMots.add(it.mot) }
        synchronized(perso) { perso.clear() }
        fichierPerso = null
    }

    private fun lire(lignes: List<String>): List<Entree> = lignes.mapNotNull { l ->
        val c = l.split('\t')
        if (c.isNotEmpty() && c[0].isNotEmpty()) Entree(c[0], c.getOrNull(2) == "1") else null
    }

    fun estLettre(cp: Int): Boolean = cp in PREMIERE_LETTRE..DERNIERE_LETTRE

    private fun tailleMot(mot: String) = mot.codePointCount(0, mot.length)

    private fun queDesLettres(mot: String): Boolean {
        var i = 0
        while (i < mot.length) { val cp = mot.codePointAt(i); if (!estLettre(cp)) return false; i += Character.charCount(cp) }
        return true
    }

    /**
     * Les [max] meilleurs mots qui commencent par [debut] (ordre logique). Le mot déjà tapé en entier
     * passe en tête, puis les mots du dictionnaire personnel (les plus utilisés d'abord), puis ceux du
     * dictionnaire du clavier (entrées entières d'abord, puis les plus courts).
     */
    fun proposer(debut: String, max: Int = 3): List<MotPropose> {
        if (debut.isEmpty()) return emptyList()
        val resultat = ArrayList<MotPropose>()
        val vus = HashSet<String>()
        val persoTrie = synchronized(perso) {
            perso.entries.filter { it.key.startsWith(debut) }
                .sortedWith(compareBy<Map.Entry<String, Int>>({ it.key != debut }, { -it.value }, { tailleMot(it.key) }))
                .map { it.key }
        }
        val dicoTrie = entrees.asSequence().filter { it.mot.startsWith(debut) }
            .sortedWith(compareBy<Entree>({ it.mot != debut }, { !it.entier }, { it.taille }))
            .map { it.mot }.toList()
        // Le mot exact, s'il existe quelque part, toujours en premier.
        if (persoTrie.firstOrNull() == debut || dicoTrie.firstOrNull() == debut) {
            resultat.add(MotPropose(debut, debut !in dicoMots)); vus.add(debut)
        }
        for (m in persoTrie) { if (resultat.size >= max) break; if (vus.add(m)) resultat.add(MotPropose(m, true)) }
        for (m in dicoTrie) { if (resultat.size >= max) break; if (vus.add(m)) resultat.add(MotPropose(m, false)) }
        return resultat
    }

    /**
     * Ajoute [mot] au dictionnaire personnel (ou compte une utilisation de plus).
     * Seulement les mots d'au moins 2 lettres AYNEHA.
     */
    fun apprendre(mot: String) {
        if (tailleMot(mot) < 2 || !queDesLettres(mot)) return
        synchronized(perso) {
            perso[mot] = (perso[mot] ?: 0) + 1
            if (perso.size > PERSO_MAX) {
                // On garde les mots les plus utilisés.
                val garde = perso.entries.sortedByDescending { it.value }.take(PERSO_MAX).map { it.key to it.value }
                perso.clear(); garde.forEach { perso[it.first] = it.second }
            }
        }
        enregistrer()
    }

    /** Retire [mot] du dictionnaire personnel. Rend vrai s'il y était. */
    fun oublier(mot: String): Boolean {
        val retire = synchronized(perso) { perso.remove(mot) != null }
        if (retire) enregistrer()
        return retire
    }

    /** Vide le dictionnaire personnel. */
    fun effacerPerso() {
        synchronized(perso) { perso.clear() }
        enregistrer()
    }

    /** Nombre de mots du dictionnaire personnel. */
    fun nombrePerso(): Int = synchronized(perso) { perso.size }

    /** Pour les réglages : nombre de mots du dictionnaire personnel, lu dans le fichier. */
    fun nombrePerso(context: Context): Int {
        charger(context)
        return nombrePerso()
    }

    /** Pour les réglages : vide le dictionnaire personnel. */
    fun effacerPerso(context: Context) {
        charger(context)
        effacerPerso()
    }

    private fun enregistrer() {
        val f = fichierPerso ?: return
        val texte = synchronized(perso) { perso.entries.joinToString("") { it.key + "\t" + it.value + "\n" } }
        try {
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(texte, Charsets.UTF_8)
            if (!tmp.renameTo(f)) { f.writeText(texte, Charsets.UTF_8); tmp.delete() }
        } catch (e: Exception) { /* espace plein : on garde en mémoire */ }
    }

    /**
     * Le mot AYNEHA juste avant le curseur, et le nombre d'unités UTF-16 qu'il occupe
     * (le clavier écrit chaque lettre entourée de RLO ... PDF). Mot vide si le curseur n'est pas
     * juste après des lettres AYNEHA.
     */
    fun motEnCours(avant: CharSequence): Pair<String, Int> {
        val rlo = AynehaKeyboardEditing.RLO
        val pdf = AynehaKeyboardEditing.PDF
        val lettres = ArrayList<Int>()
        var i = avant.length
        var unites = 0
        while (i > 0) {
            val debut: Int
            val cp: Int
            if (avant[i - 1] == pdf && i >= 4 && avant[i - 4] == rlo &&
                Character.isHighSurrogate(avant[i - 3]) && Character.isLowSurrogate(avant[i - 2])
            ) {
                cp = Character.toCodePoint(avant[i - 3], avant[i - 2]); debut = i - 4
            } else if (i >= 2 && Character.isLowSurrogate(avant[i - 1]) && Character.isHighSurrogate(avant[i - 2])) {
                cp = Character.toCodePoint(avant[i - 2], avant[i - 1]); debut = i - 2
            } else break
            if (!estLettre(cp)) break
            lettres.add(0, cp)
            unites += i - debut
            i = debut
        }
        val sb = StringBuilder()
        lettres.forEach { sb.appendCodePoint(it) }
        return sb.toString() to unites
    }

    /** Vrai si [texte] (ce que le clavier va écrire) est une lettre AYNEHA, donc continue le mot en cours. */
    fun continueLeMot(texte: String): Boolean {
        val t = texte.replace(AynehaKeyboardEditing.RLO.toString(), "").replace(AynehaKeyboardEditing.PDF.toString(), "")
        return t.isNotEmpty() && queDesLettres(t)
    }

    /** Le mot écrit comme le fait le clavier : chaque lettre entourée de RLO ... PDF. */
    fun envelopper(mot: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < mot.length) {
            val cp = mot.codePointAt(i)
            sb.append(wrapRtl(String(Character.toChars(cp))))
            i += Character.charCount(cp)
        }
        return sb.toString()
    }
}
