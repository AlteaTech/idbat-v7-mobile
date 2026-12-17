package com.idbat.mobile.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.idbat.mobile.data.AppDatabase
import com.idbat.mobile.data.entities.MatiereSiteEntity
import com.idbat.mobile.data.entities.SeuilEtatEntity
import com.idbat.mobile.data.model.SaisieMatiereLigne
import com.idbat.mobile.data.model.SeuilQuantite
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SaisieMatiereViewModel @Inject constructor(
    private val database: AppDatabase
) : ViewModel() {

    private val _siteId = MutableStateFlow(0L)

    /** #493 : seuils « Quantité déposée » de l'usager + matières de chacun (seuilId → matieresSiteId). */
    private data class SeuilsQuantite(
        val seuils: List<SeuilEtatEntity> = emptyList(),
        val liens: Map<Long, Set<Long>> = emptyMap()
    )
    private val _seuilsQuantite = MutableStateFlow(SeuilsQuantite())

    /**
     * Matières actives du site proposées à la saisie. #493 RG4.2 : sans celles des seuils en quantité
     * bloquants dont la quantité autorisée est atteinte.
     */
    val matieres: StateFlow<List<MatiereSiteEntity>> = _siteId
        .flatMapLatest { id -> database.matiereSiteDao().getMatieresBySiteFlow(id) }
        .combine(_seuilsQuantite) { matieres, sq ->
            val bloquees = SeuilQuantite.matieresBloquees(sq.seuils, sq.liens)
            matieres.filter { it.matiereId !in bloquees }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _lignes = MutableStateFlow<List<SaisieMatiereLigne>>(emptyList())
    val lignes: StateFlow<List<SaisieMatiereLigne>> = _lignes.asStateFlow()

    fun setSiteId(id: Long) {
        _siteId.value = id
    }

    /** #493 : charge les seuils en quantité de l'usager (cumul local inclus). Pas d'usager → aucun plafond. */
    fun setUsagerId(usagerId: Long?) {
        if (usagerId == null) {
            _seuilsQuantite.value = SeuilsQuantite()
            return
        }
        viewModelScope.launch {
            val seuils = database.seuilEtatDao().getSeuilsByUsager(usagerId)
                .filter { SeuilQuantite.estQuantite(it) }
            val liens = if (seuils.isEmpty()) emptyMap() else SeuilQuantite.liensParSeuil(
                database.seuilMatiereSiteDao().getBySeuils(seuils.map { it.seuilId })
                    .map { it.seuilId to it.matieresSiteId }
            )
            _seuilsQuantite.value = SeuilsQuantite(seuils, liens)
        }
    }

    /**
     * #493 RG5/RG6/RG7 : la quantité de [ligne] dépasse la quantité encore autorisée par au moins un
     * seuil en quantité de sa matière, compte tenu du déjà-déposé et des autres matières du même seuil
     * saisies dans ce dépôt. [editingIndex] : ligne remplacée (exclue du cumul), null pour un ajout.
     */
    fun depasseQuantiteAutorisee(ligne: SaisieMatiereLigne, editingIndex: Int?): Boolean {
        val sq = _seuilsQuantite.value
        if (sq.seuils.isEmpty()) return false
        val autres = _lignes.value
            .filterIndexed { i, _ -> i != editingIndex }
            .map { it.matiere.matiereId to SeuilQuantite.quantite(it.quantite) }
        return SeuilQuantite.depassePlafond(
            sq.seuils, sq.liens, ligne.matiere.matiereId, SeuilQuantite.quantite(ligne.quantite), autres
        )
    }

    fun resetLignes() {
        _lignes.value = emptyList()
    }

    fun ajouterLigne(ligne: SaisieMatiereLigne) {
        _lignes.value = _lignes.value + ligne
    }

    fun modifierLigne(index: Int, ligne: SaisieMatiereLigne) {
        val list = _lignes.value.toMutableList()
        list[index] = ligne
        _lignes.value = list
    }

    fun supprimerLigne(index: Int) {
        val list = _lignes.value.toMutableList()
        list.removeAt(index)
        _lignes.value = list
    }
}
