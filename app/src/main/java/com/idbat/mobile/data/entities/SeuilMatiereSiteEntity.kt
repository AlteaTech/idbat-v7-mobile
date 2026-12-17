package com.idbat.mobile.data.entities

import androidx.room.Entity
import androidx.room.Index

/**
 * #493 : matière comptabilisée par un seuil « Quantité déposée ». `matieresSiteId` = id MatieresSite back
 * (= `MatiereSiteEntity.matiereId`, renvoyé dans `PassageMatiereRequest.matieresSiteId`).
 * Sans FK : vidée/réinsérée à chaque synchro (login + descendante).
 */
@Entity(
    tableName = "seuil_matiere_site",
    primaryKeys = ["seuilId", "matieresSiteId"],
    indices = [Index("matieresSiteId")]
)
data class SeuilMatiereSiteEntity(
    val seuilId: Long,
    val matieresSiteId: Long
)
