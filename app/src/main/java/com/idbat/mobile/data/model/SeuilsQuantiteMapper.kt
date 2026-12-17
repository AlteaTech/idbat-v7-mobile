package com.idbat.mobile.data.model

import com.idbat.mobile.data.entities.SeuilMatiereSiteEntity
import com.idbat.mobile.generated.client.model.SeuilMatiereSiteDmo

/** #493 : DMO → entités, partagé entre AuthManager (login) et SyncManager.applyDiff (descendante). */
fun List<SeuilMatiereSiteDmo>.toSeuilMatiereSiteEntities() =
    map { SeuilMatiereSiteEntity(seuilId = it.seuilId, matieresSiteId = it.matieresSiteId) }.distinct()
