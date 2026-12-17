package com.idbat.mobile.data.model

import com.idbat.mobile.data.entities.SeuilEtatEntity
import java.math.BigDecimal

/**
 * #493 — Seuils « Quantité déposée » (seuilDetailType = "Quantite").
 *
 * - Un seuil en quantité ne bloque **jamais** tout le passage (cf. [SeuilEvalue.bloque]) :
 *   bloquant et atteint, il retire seulement ses matières de la saisie (RG4.2), et ne bloque l'usager
 *   que s'il ne reste plus aucune matière à proposer (RG4.3).
 * - Plafond de saisie (RG5/RG6/RG7) : pour chaque seuil contenant la matière,
 *   `restant = autorisée − déposée − Σ quantités des autres matières du même seuil dans ce dépôt`.
 * - `nbPassagesEffectues` / `nbPassagesAutorises` ne sont pas significatifs pour ces seuils.
 *
 * Calculs en [BigDecimal] (quantités saisies en texte, cumul stocké en Double) pour éviter les arrondis
 * binaires (0,1 + 0,2…). Les messages reprennent ceux du back (UsagersMapper.toSeuilEtatQuantiteDmo).
 */
object SeuilQuantite {

    const val TYPE = "Quantite"

    fun estQuantite(seuil: SeuilEtatEntity): Boolean =
        seuil.seuilDetailType.equals(TYPE, ignoreCase = true)

    private fun Double?.toBd(): BigDecimal = this?.let { BigDecimal.valueOf(it) } ?: BigDecimal.ZERO

    /** Quantité saisie (« 4.5 », séparateur déjà normalisé) → BigDecimal ; invalide → 0. */
    fun quantite(texte: String): BigDecimal =
        texte.trim().replace(',', '.').toBigDecimalOrNull() ?: BigDecimal.ZERO

    /** Quantité autorisée atteinte ou dépassée (`isAlerte = false` côté back). */
    fun estAtteint(seuil: SeuilEtatEntity): Boolean {
        if (!seuil.isAlerte) return true
        val autorisee = seuil.quantiteAutorisee ?: return false
        return seuil.quantiteDeposee.toBd() >= BigDecimal.valueOf(autorisee)
    }

    /** RG4 : seuil en quantité bloquant et atteint → ses matières ne sont plus proposées. */
    fun bloqueMatieres(seuil: SeuilEtatEntity): Boolean =
        estQuantite(seuil) && seuil.isBloquant && estAtteint(seuil)

    /** seuilId → matières (matieresSiteId) comptabilisées par ce seuil. */
    fun liensParSeuil(liens: List<Pair<Long, Long>>): Map<Long, Set<Long>> =
        liens.groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() }

    /** RG4.2 : matières (matieresSiteId) retirées de la saisie. */
    fun matieresBloquees(seuils: List<SeuilEtatEntity>, liens: Map<Long, Set<Long>>): Set<Long> =
        seuils.filter { bloqueMatieres(it) }.flatMap { liens[it.seuilId].orEmpty() }.toSet()

    /**
     * RG4.3 : plus aucune matière active du site à proposer **à cause** d'un seuil en quantité
     * (un site sans matière active ne bloque pas l'usager pour autant).
     */
    fun aucuneMatiereDisponible(matieresActivesSite: Collection<Long>, bloquees: Set<Long>): Boolean =
        bloquees.isNotEmpty() && matieresActivesSite.isNotEmpty() && matieresActivesSite.all { it in bloquees }

    /**
     * RG5.1/RG6 : quantité encore saisissable pour [matiereId] au titre de [seuil], compte tenu du cumul
     * déjà déposé (back + local) et des autres matières du même seuil déjà saisies dans ce dépôt (RG5.2).
     * [lignesDepot] : (matieresSiteId, quantité) des lignes du dépôt **hors** ligne en cours de saisie.
     */
    fun restant(
        seuil: SeuilEtatEntity,
        matieresDuSeuil: Set<Long>,
        matiereId: Long,
        lignesDepot: List<Pair<Long, BigDecimal>>
    ): BigDecimal {
        val autorisee = seuil.quantiteAutorisee.toBd()
        val dejaSaisi = lignesDepot
            .filter { (id, _) -> id != matiereId && id in matieresDuSeuil }
            .fold(BigDecimal.ZERO) { acc, (_, q) -> acc + q }
        return autorisee - seuil.quantiteDeposee.toBd() - dejaSaisi
    }

    /**
     * RG5/RG6/RG7 : la quantité saisie dépasse le restant d'au moins un seuil en quantité contenant
     * la matière (bloquant ou non). Une matière sans seuil n'est jamais plafonnée.
     */
    fun depassePlafond(
        seuils: List<SeuilEtatEntity>,
        liens: Map<Long, Set<Long>>,
        matiereId: Long,
        quantite: BigDecimal,
        lignesDepot: List<Pair<Long, BigDecimal>>
    ): Boolean = seuils
        .filter { estQuantite(it) && it.quantiteAutorisee != null }
        .any { seuil ->
            val matieres = liens[seuil.seuilId].orEmpty()
            matiereId in matieres && quantite > restant(seuil, matieres, matiereId, lignesDepot)
        }

    /**
     * Cumul local après un dépôt enregistré, en attendant la synchro (back = source de vérité).
     * Mêmes règles que le back : `isAlerte = déposée < autorisée`,
     * `isPreventionAtteinte = !isAlerte || déposée >= floor(prévention × autorisée / 100)`,
     * `messageAtteint` périmé → null (repli sur le libellé local). Seuil non concerné → null.
     */
    fun apresDepot(
        seuil: SeuilEtatEntity,
        matieresDuSeuil: Set<Long>,
        lignesDepot: List<Pair<Long, BigDecimal>>
    ): SeuilEtatEntity? {
        if (!estQuantite(seuil)) return null
        val ajout = lignesDepot
            .filter { (id, _) -> id in matieresDuSeuil }
            .fold(BigDecimal.ZERO) { acc, (_, q) -> acc + q }
        if (ajout.signum() == 0) return null
        val deposee = seuil.quantiteDeposee.toBd() + ajout
        val autorisee = seuil.quantiteAutorisee.toBd()
        val isAlerte = deposee < autorisee
        val prevention = BigDecimal.valueOf(
            Math.floor(seuil.seuilDetailSeuilPrevention * autorisee.toDouble() / 100.0)
        )
        return seuil.copy(
            quantiteDeposee = deposee.toDouble(),
            isAlerte = isAlerte,
            isPreventionAtteinte = !isAlerte || deposee >= prevention,
            messageAtteint = null
        )
    }

    /** « 2.50 » → « 2,5 », suivi de l'unité si connue (même format que le back). */
    fun formater(quantite: Double?, unite: String?): String {
        val valeur = quantite.toBd().stripTrailingZeros().toPlainString().replace('.', ',')
        return if (unite.isNullOrBlank()) valeur else "$valeur $unite"
    }

    fun messageAtteint(seuil: SeuilEtatEntity, periode: String): String =
        "Seuil ${seuil.nom} atteint, ${formater(seuil.quantiteDeposee, seuil.uniteLibelle)} déposés " +
            "$periode pour ${formater(seuil.quantiteAutorisee, seuil.uniteLibelle)} autorisés"

    fun messagePrevention(seuil: SeuilEtatEntity, periode: String): String =
        "Le seuil ${seuil.nom} autorise ${formater(seuil.quantiteAutorisee, seuil.uniteLibelle)} $periode, " +
            "${formater(seuil.quantiteDeposee, seuil.uniteLibelle)} déjà déposés"
}
