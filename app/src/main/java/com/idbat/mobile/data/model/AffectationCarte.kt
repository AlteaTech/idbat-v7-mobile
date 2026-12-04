package com.idbat.mobile.data.model

import java.util.Calendar

/**
 * #549 : bornes d'affectation d'une carte (`usager_cartes.dateDebut` / `dateFin`).
 *
 * Les dates d'affectation viennent du back en `LocalDate` et sont stockées à **minuit (heure locale)**.
 * Une carte dont la fin d'affectation est **aujourd'hui** doit encore passer en déchetterie (RG1) :
 * on compare donc `dateFin` au **début du jour courant**, pas à l'instant présent
 * (sinon `dateFin = aujourd'hui 00:00 < maintenant` → « carte inconnue »).
 */
object AffectationCarte {

    /** Minuit (heure locale) du jour de [now], en millisecondes epoch. */
    fun debutDuJour(now: Long = System.currentTimeMillis()): Long =
        Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
}
