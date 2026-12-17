package com.idbat.mobile.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.idbat.mobile.data.AppDatabase
import com.idbat.mobile.data.entities.PassageEntity
import com.idbat.mobile.data.entities.PassageRefuseEntity
import com.idbat.mobile.data.model.DecompteUnites
import com.idbat.mobile.data.model.PassageSaveState
import com.idbat.mobile.data.model.SeuilEvalue
import com.idbat.mobile.data.model.SeuilQuantite
import com.idbat.mobile.singleton.AuthManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*
import javax.inject.Inject

@HiltViewModel
class PassageViewModel @Inject constructor(
    private val database: AppDatabase,
    private val authManager: AuthManager
) : ViewModel() {

    private val _saveState = MutableStateFlow<PassageSaveState>(PassageSaveState.Idle)
    val saveState: StateFlow<PassageSaveState> = _saveState.asStateFlow()

    // #513 : seuils de l'usager évalués pour la carte présentée (unités de passage, cf. SeuilAtteint)
    private val _seuils = MutableStateFlow<List<SeuilEvalue>>(emptyList())
    val seuils: StateFlow<List<SeuilEvalue>> = _seuils.asStateFlow()

    // #493 RG4.3 : les seuils en quantité bloquants atteints retirent toutes les matières actives du site
    private val _toutesMatieresBloquees = MutableStateFlow(false)
    val toutesMatieresBloquees: StateFlow<Boolean> = _toutesMatieresBloquees.asStateFlow()

    // Liste noire de la carte présentée (null = pas en liste noire / carte inconnue)
    data class ListeNoireInfo(val libelle: String?)
    private val _listeNoire = MutableStateFlow<ListeNoireInfo?>(null)
    val listeNoire: StateFlow<ListeNoireInfo?> = _listeNoire.asStateFlow()

    fun loadSeuils(usagerId: Long?, contratId: Long, carteId: Long?, siteId: Long) {
        if (usagerId == null) {
            _seuils.value = emptyList()
            _toutesMatieresBloquees.value = false
            return
        }
        viewModelScope.launch {
            val seuils = database.seuilEtatDao().getSeuilsByUsager(usagerId)
            val contrat = database.contratDao().getContratById(contratId)
            val carte = carteId?.let { database.carteContratDao().getCarteById(it) }
            val evalues = seuils.map { SeuilEvalue.evaluer(it, contrat, carte) }

            // #493 RG4.3 : matières retirées par les seuils en quantité bloquants atteints (RG4.2)
            val seuilsQuantiteBloquants = seuils.filter { SeuilQuantite.bloqueMatieres(it) }
            val toutesBloquees = if (seuilsQuantiteBloquants.isEmpty()) false else {
                val liens = SeuilQuantite.liensParSeuil(
                    database.seuilMatiereSiteDao().getBySeuils(seuilsQuantiteBloquants.map { it.seuilId })
                        .map { it.seuilId to it.matieresSiteId }
                )
                val actives = database.matiereSiteDao().getMatieresBySite(siteId)
                    .filter { it.isEnable }.map { it.matiereId }
                SeuilQuantite.aucuneMatiereDisponible(actives, SeuilQuantite.matieresBloquees(seuilsQuantiteBloquants, liens))
            }
            // seuils d'abord : le commentaire du refus (RG4.3) est construit à partir d'eux
            _seuils.value = evalues
            _toutesMatieresBloquees.value = toutesBloquees
        }
    }

    fun loadListeNoire(carteId: Long?) {
        if (carteId == null) {
            _listeNoire.value = null
            return
        }
        viewModelScope.launch {
            val carte = database.carteContratDao().getCarteById(carteId)
            _listeNoire.value = if (carte?.isEnListeNoire == true) {
                ListeNoireInfo(libelle = carte.motifListeNoireLibelle)
            } else {
                null
            }
        }
    }

    fun enregistrerPassage(
        contratId: Long,
        siteId: Long,
        carteId: Long?,
        uidCarte: String? = null,
        soldePointsAvant: Double? = null,
        usagerId: Long? = null
    ) {
        if (_saveState.value == PassageSaveState.Saving) return
        viewModelScope.launch {
            _saveState.value = PassageSaveState.Saving
            try {
                val userTp = authManager.authState.value.loggedInUtilisateurTp
                    ?: throw IllegalStateException("Utilisateur non connecté")

                val contrat = database.contratDao().getContratById(contratId)
                    ?: throw IllegalStateException("Contrat introuvable")

                val site = database.siteDao().getSiteById(siteId)
                    ?: throw IllegalStateException("Site introuvable")

                val dateHeure = System.currentTimeMillis()
                val dateSuffix = SimpleDateFormat("yyyyMMddHHmmss", Locale.FRANCE).format(Date(dateHeure))
                val numeroBonPassage = "${contrat.trigramme}${site.trigramme}$dateSuffix"

                // #489 : unités décomptées (carte 'I' sur contrat à décompte, sinon 1)
                val carte = carteId?.let { database.carteContratDao().getCarteById(it) }
                val nbUnitesDecomptees = DecompteUnites.nbUnitesDecomptees(contrat, carte)

                database.passageDao().insertPassage(
                    PassageEntity(
                        dateHeure = dateHeure,
                        contratId = contratId,
                        siteId = siteId,
                        carteId = carteId,
                        userTpId = userTp.id,
                        numeroBonPassage = numeroBonPassage,
                        uidCarte = uidCarte,
                        soldePointsAvant = soldePointsAvant,
                        // Accès simple : aucune matière → valeur 0, solde inchangé
                        valeurPoints = 0.0,
                        nouveauSoldePoints = soldePointsAvant,
                        // RG1.1 : passage accès simple → mode de paiement 0 (Accès simple)
                        modePaiement = 0,
                        transactionId = java.util.UUID.randomUUID().toString(),
                        nbUnitesDecomptees = nbUnitesDecomptees
                    )
                )
                // #513 : compteurs de seuils locaux en attendant la synchro (back = source de vérité)
                usagerId?.let { database.seuilEtatDao().appliquerPassage(it, nbUnitesDecomptees) }
                _saveState.value = PassageSaveState.Success
            } catch (e: Exception) {
                _saveState.value = PassageSaveState.Error(e.message ?: "Erreur inconnue")
            }
        }
    }

    /**
     * RG1/RG2/RG3 : enregistre un **passage refusé** (outbox). Appelé au clic sur « Fermer » quand
     * l'usager est bloqué (liste noire / seuil). `commentaire` = message d'alerte justifiant le refus.
     * Best-effort en arrière-plan (pas d'état exposé à l'UI, qui navigue immédiatement).
     */
    fun enregistrerPassageRefuse(
        contratId: Long,
        siteId: Long,
        carteId: Long?,
        commentaire: String,
        usagerId: Long? = null,
        uidCarte: String? = null,
        emailUsager: String? = null
    ) {
        viewModelScope.launch {
            try {
                val userTp = authManager.authState.value.loggedInUtilisateurTp ?: return@launch
                database.passageRefuseDao().insert(
                    PassageRefuseEntity(
                        dateHeure = System.currentTimeMillis(),
                        contratId = contratId,
                        siteId = siteId,
                        carteId = carteId,
                        usagerId = usagerId,
                        userTpId = userTp.id,
                        commentaire = commentaire,
                        uidCarte = uidCarte,
                        emailUsager = emailUsager,
                        transactionId = java.util.UUID.randomUUID().toString()
                    )
                )
            } catch (_: Exception) {
                // best-effort : un échec d'enregistrement ne doit pas bloquer la fermeture de l'écran
            }
        }
    }

    fun resetState() {
        _saveState.value = PassageSaveState.Idle
    }
}
