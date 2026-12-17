package com.idbat.mobile.data.entities

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "seuil_etat",
    primaryKeys = ["usagerId", "seuilId"],
    foreignKeys = [
        ForeignKey(
            entity = UsagerEntity::class,
            parentColumns = ["id"],
            childColumns = ["usagerId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("usagerId")]
)
data class SeuilEtatEntity(
    val usagerId: Long,
    val seuilId: Long,
    val nom: String,
    val nbPassagesAutorises: Int,
    val nbPassagesEffectues: Int,
    val isAlerte: Boolean,
    // #487 : le back distingue l'avertissement (isAlerte) du blocage (isBloquant, rechargements inclus)
    val isBloquant: Boolean = false,
    val seuilDetailNom: String,
    val seuilDetailType: String,
    val seuilDetailPeriode: String,
    val seuilDetailNbPassage: Int?,
    val seuilDetailSeuilPrevention: Int,
    val seuilDetailContratId: Long,
    // #513 : false = usager sous la prévention (seuil transmis seulement pour les unités restantes,
    // contrat à décompte) → rien à afficher sauf si la carte dépasse les unités restantes.
    // true par défaut = comportement d'avant (lignes locales antérieures à la colonne).
    val isPreventionAtteinte: Boolean = true,
    // #513 RG3.2 : libellé « Seuil X atteint… » calculé par le back (période exacte). null = ancienne ligne.
    val messageAtteint: String? = null,
    // #493 : seuil « Quantité déposée » (seuilDetailType = "Quantite"), null pour un seuil en passages.
    // nbPassagesEffectues / nbPassagesAutorises ne sont pas significatifs pour ces seuils.
    val quantiteAutorisee: Double? = null,
    /** Cumul déposé sur la période (back), augmenté localement à chaque dépôt entre deux synchros. */
    val quantiteDeposee: Double? = null,
    val uniteLibelle: String? = null
)
