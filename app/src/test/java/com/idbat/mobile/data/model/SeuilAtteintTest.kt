package com.idbat.mobile.data.model

import com.idbat.mobile.data.entities.CarteContratEntity
import com.idbat.mobile.data.entities.ContratEntity
import com.idbat.mobile.data.entities.SeuilEtatEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** #513 — seuils en unités de passage (miroir de SeuilAtteintHelper.estAtteintPourCarte côté back). */
class SeuilAtteintTest {

    private fun contrat(decompte: Boolean) =
        ContratEntity(id = 1L, trigramme = "TST", nom = "Test", hasDecompteunites = decompte)

    private fun carte(type: String?, unites: Int?) = CarteContratEntity(
        id = 10L, libelle = "AB-123-CD", type = type, valeur = "AB-123-CD", uidRfid = null,
        isCreationByQRCode = false, carteGriseJ1 = null, carteGriseF3 = null,
        contratId = 1L, carteId = 10L, nbUnitesADecompter = unites
    )

    /** Usager à 27 unités sur un seuil annuel de 30, en zone de prévention (isAlerte = true). */
    private fun seuil(
        isAlerte: Boolean = true, isBloquant: Boolean = true, effectues: Int = 27, autorises: Int = 30,
        isPreventionAtteinte: Boolean = true, nom: String = "Annuel", periode: String = "annuel",
        messageAtteint: String? = null
    ) =
        SeuilEtatEntity(
            usagerId = 100L, seuilId = 5L, nom = nom, nbPassagesAutorises = autorises,
            nbPassagesEffectues = effectues, isAlerte = isAlerte, isBloquant = isBloquant,
            seuilDetailNom = nom, seuilDetailType = "Periode", seuilDetailPeriode = periode,
            seuilDetailNbPassage = autorises, seuilDetailSeuilPrevention = 75, seuilDetailContratId = 1L,
            isPreventionAtteinte = isPreventionAtteinte, messageAtteint = messageAtteint
        )

    // ── Mise à jour locale entre deux synchros (apresPassage) ───────────────────

    @Test
    fun `apresPassage - 10 sur 30 plus 6u reste sous la prevention`() {
        val s = SeuilAtteint.apresPassage(seuil(effectues = 10, isPreventionAtteinte = false), 6)
        assertEquals(16, s.nbPassagesEffectues)
        assertTrue(s.isAlerte)
        assertFalse(s.isPreventionAtteinte) // floor(75 × 30 / 100) = 22
    }

    @Test
    fun `apresPassage - franchit la prevention a floor(75 x 30 sur 100) = 22`() {
        val s = SeuilAtteint.apresPassage(seuil(effectues = 20, isPreventionAtteinte = false), 2)
        assertEquals(22, s.nbPassagesEffectues)
        assertTrue(s.isAlerte)
        assertTrue(s.isPreventionAtteinte)
    }

    @Test
    fun `apresPassage - atteint le plafond, messageAtteint perime remplace par le libelle local`() {
        val s = SeuilAtteint.apresPassage(seuil(messageAtteint = "Seuil Annuel atteint, 27 passages sur l'année pour 30 autorisés"), 3)
        assertEquals(30, s.nbPassagesEffectues)
        assertFalse(s.isAlerte)
        assertTrue(s.isPreventionAtteinte)
        assertEquals(null, s.messageAtteint)
        assertEquals("Seuil Annuel atteint, 30 passages sur l'année pour 30 autorisés", SeuilEvalue.evaluer(s, contrat(true), carte("I", 1)).message)
    }

    @Test
    fun `apresPassage - CHLOE 3 sur 6 plus 2u passe en prevention (floor 4,5 = 4)`() {
        val s = SeuilAtteint.apresPassage(seuilChloe(), 2)
        assertEquals(5, s.nbPassagesEffectues)
        assertTrue(s.isAlerte)
        assertTrue(s.isPreventionAtteinte)
        // passage suivant avec la carte 2u : 2 > 1 restante → atteint, libellé local avec la bonne période
        val e = SeuilEvalue.evaluer(s, contrat(true), carte("I", 2))
        assertTrue(e.bloque)
        assertEquals("Seuil TEST513 Journalier atteint, 5 passages sur la journée pour 6 autorisés", e.message)
    }

    @Test
    fun `comptePassages - seul le type passage est incremente`() {
        assertTrue(SeuilAtteint.comptePassages(seuil()))
        assertFalse(SeuilAtteint.comptePassages(seuil().copy(seuilDetailType = "V")))
    }

    // ── #513 complément : isPreventionAtteinte = false (sous la prévention) ─────

    private val msgChloe = "Seuil TEST513 Journalier atteint, 3 passages sur la journée pour 6 autorisés"
    private fun seuilChloe() = seuil(
        effectues = 3, autorises = 6, isPreventionAtteinte = false,
        nom = "TEST513 Journalier", periode = "Quotidien", messageAtteint = msgChloe
    )

    @Test
    fun `BRUNO 10 sur 30 sous prevention, carte 6u - accepte, rien affiche`() {
        val e = SeuilEvalue.evaluer(seuil(effectues = 10, isPreventionAtteinte = false), contrat(true), carte("I", 6))
        assertFalse(e.atteint)
        assertFalse(e.visible)
        assertFalse(e.bloque)
    }

    @Test
    fun `CHLOE 3 sur 6 sous prevention, carte 6u - refuse avec messageAtteint du back`() {
        val e = SeuilEvalue.evaluer(seuilChloe(), contrat(true), carte("I", 6))
        assertTrue(e.atteint)
        assertTrue(e.atteintParUnites)
        assertTrue(e.visible)
        assertTrue(e.bloque)
        assertEquals(msgChloe, e.message)
    }

    @Test
    fun `CHLOE 3 sur 6 sous prevention, carte 2u - accepte, rien affiche`() {
        val e = SeuilEvalue.evaluer(seuilChloe(), contrat(true), carte("I", 2))
        assertFalse(e.atteint)
        assertFalse(e.visible)
        assertFalse(e.bloque)
    }

    @Test
    fun `sous prevention, carte C ou unites null ou contrat sans decompte - rien affiche`() {
        listOf(
            contrat(true) to carte("C", 6),
            contrat(true) to carte("I", null),
            contrat(false) to carte("I", 6)
        ).forEach { (c, k) ->
            val e = SeuilEvalue.evaluer(seuilChloe(), c, k)
            assertFalse(e.atteint)
            assertFalse(e.visible)
        }
    }

    @Test
    fun `ALICE 27 sur 30 en prevention, carte 3u ou code-barres - avertissement de prevention`() {
        listOf(carte("I", 3), carte("C", null)).forEach { k ->
            val e = SeuilEvalue.evaluer(seuil(), contrat(true), k)
            assertFalse(e.atteint)
            assertTrue(e.visible)
            assertFalse(e.bloque)
            assertEquals("Le seuil Annuel autorise 30 passages sur l'année, 27 déjà effectués", e.message)
        }
    }

    @Test
    fun `DENIS 30 sur 30 - refuse, libelle local historique`() {
        val e = SeuilEvalue.evaluer(
            seuil(isAlerte = false, effectues = 30, messageAtteint = "ignoré hors RG3"), contrat(true), carte("I", 1)
        )
        assertTrue(e.bloque)
        assertTrue(e.visible)
        assertEquals("Seuil Annuel atteint, 30 passages sur l'année pour 30 autorisés", e.message)
    }

    // ── RG3 : exemple du ticket 27/30 ──────────────────────────────────────────

    @Test
    fun `27 sur 30 avec vehicule de 6 unites - seuil atteint, bloque, libelle atteint`() {
        val e = SeuilEvalue.evaluer(seuil(), contrat(true), carte("I", 6))
        assertTrue(e.atteint)
        assertTrue(e.atteintParUnites)
        assertTrue(e.bloque)
        // RG3.2 : libellé « atteint » même si 27 < 30
        assertEquals("Seuil Annuel atteint, 27 passages sur l'année pour 30 autorisés", e.message)
    }

    @Test
    fun `27 sur 30 avec vehicule de 3 unites - passe (egalite non stricte)`() {
        val e = SeuilEvalue.evaluer(seuil(), contrat(true), carte("I", 3))
        assertFalse(e.atteint)
        assertFalse(e.atteintParUnites)
        assertFalse(e.bloque)
        assertEquals("Le seuil Annuel autorise 30 passages sur l'année, 27 déjà effectués", e.message)
    }

    @Test
    fun `27 sur 30 avec vehicule de 1 ou 2 unites - passe`() {
        assertFalse(SeuilAtteint.estAtteint(seuil(), contrat(true), carte("I", 1)))
        assertFalse(SeuilAtteint.estAtteint(seuil(), contrat(true), carte("I", 2)))
    }

    @Test
    fun `seuil non bloquant atteint par unites - atteint mais pas bloque`() {
        val e = SeuilEvalue.evaluer(seuil(isBloquant = false), contrat(true), carte("I", 6))
        assertTrue(e.atteint)
        assertTrue(e.atteintParUnites)
        assertFalse(e.bloque)
    }

    // ── RG1 / RG2 : hors règle → comportement historique (atteint = !isAlerte) ──

    @Test
    fun `contrat sans decompte - regle ignoree`() {
        val e = SeuilEvalue.evaluer(seuil(), contrat(false), carte("I", 6))
        assertFalse(e.atteint)
        assertFalse(e.atteintParUnites)
    }

    @Test
    fun `carte de type C - regle ignoree`() {
        val e = SeuilEvalue.evaluer(seuil(), contrat(true), carte("C", 6))
        assertFalse(e.atteint)
        assertFalse(e.atteintParUnites)
    }

    @Test
    fun `nbUnitesADecompter null - regle ignoree`() {
        val e = SeuilEvalue.evaluer(seuil(), contrat(true), carte("I", null))
        assertFalse(e.atteint)
        assertFalse(e.atteintParUnites)
    }

    @Test
    fun `carte ou contrat absents - regle ignoree`() {
        assertFalse(SeuilAtteint.estAtteint(seuil(), null, carte("I", 6)))
        assertFalse(SeuilAtteint.estAtteint(seuil(), contrat(true), null))
    }

    // ── Comportement existant : seuil déjà atteint (isAlerte = false) ──────────

    @Test
    fun `seuil deja atteint - toujours atteint, pas compte comme RG3`() {
        listOf(contrat(false) to carte("C", null), contrat(true) to carte("I", 1)).forEach { (c, k) ->
            val e = SeuilEvalue.evaluer(seuil(isAlerte = false, effectues = 30), c, k)
            assertTrue(e.atteint)
            assertFalse(e.atteintParUnites)
            assertTrue(e.bloque)
            assertEquals("Seuil Annuel atteint, 30 passages sur l'année pour 30 autorisés", e.message)
        }
    }

    // ── #493 : seuils « Quantité déposée » ──────────────────────────────────────

    /** Seuil en quantité : 5 m3 autorisés sur l'année, prévention 80 % (= floor(4) m3). */
    private fun seuilQ(
        seuilId: Long = 7L, deposee: Double = 0.0, autorisee: Double = 5.0, isBloquant: Boolean = true,
        nom: String = "Gravats", messageAtteint: String? = null
    ): SeuilEtatEntity {
        val isAlerte = deposee < autorisee
        return SeuilEtatEntity(
            usagerId = 100L, seuilId = seuilId, nom = nom,
            // le back envoie nbPassagesEffectues = 0 et nbPassagesAutorises = la quantité : à ignorer
            nbPassagesAutorises = autorisee.toInt(), nbPassagesEffectues = 0,
            isAlerte = isAlerte, isBloquant = isBloquant,
            seuilDetailNom = nom, seuilDetailType = "Quantite", seuilDetailPeriode = "Annuel",
            seuilDetailNbPassage = autorisee.toInt(), seuilDetailSeuilPrevention = 80, seuilDetailContratId = 1L,
            isPreventionAtteinte = !isAlerte || deposee >= 4.0, messageAtteint = messageAtteint,
            quantiteAutorisee = autorisee, quantiteDeposee = deposee, uniteLibelle = "m3"
        )
    }

    private fun bd(v: String) = java.math.BigDecimal(v)

    @Test
    fun `quantite - atteint et bloquant ne bloque pas le passage mais retire ses matieres`() {
        val e = SeuilEvalue.evaluer(seuilQ(deposee = 5.0), contrat(true), carte("I", 3))
        assertTrue(e.atteint)
        assertFalse(e.atteintParUnites)
        assertFalse(e.bloque)
        assertTrue(e.bloqueMatieres)
        assertTrue(e.visible)
    }

    @Test
    fun `quantite - atteint non bloquant ne retire aucune matiere (RG3_2)`() {
        val e = SeuilEvalue.evaluer(seuilQ(deposee = 5.0, isBloquant = false), contrat(false), null)
        assertTrue(e.atteint)
        assertFalse(e.bloque)
        assertFalse(e.bloqueMatieres)
    }

    @Test
    fun `quantite - pas de logique unites 513 meme carte I sur contrat a decompte`() {
        // 1 m3 restant, carte à 3 unités : en passages ce serait atteint (RG3 #513), pas en quantité
        val s = seuilQ(deposee = 4.0)
        assertFalse(SeuilAtteint.estAtteintParUnites(s, contrat(true), carte("I", 3)))
        assertFalse(SeuilEvalue.evaluer(s, contrat(true), carte("I", 3)).atteint)
    }

    @Test
    fun `quantite - libelles en quantite miroir du back`() {
        assertEquals(
            "Le seuil Gravats autorise 5 m3 sur l'année, 4,5 m3 déjà déposés",
            SeuilEvalue.evaluer(seuilQ(deposee = 4.5), contrat(false), null).message
        )
        assertEquals(
            "Seuil Gravats atteint, 5 m3 déposés sur l'année pour 5 m3 autorisés",
            SeuilEvalue.evaluer(seuilQ(deposee = 5.0), contrat(false), null).message
        )
        // libellé back conservé tant qu'il n'est pas périmé par un cumul local
        assertEquals(
            "back",
            SeuilEvalue.evaluer(seuilQ(deposee = 5.0, messageAtteint = "back"), contrat(false), null).message
        )
    }

    @Test
    fun `quantite - jamais incremente comme un passage`() {
        assertFalse(SeuilAtteint.comptePassages(seuilQ()))
    }

    @Test
    fun `RG4_2 - seules les matieres des seuils bloquants atteints sont retirees`() {
        val seuils = listOf(
            seuilQ(seuilId = 1L, deposee = 5.0),                     // bloquant atteint
            seuilQ(seuilId = 2L, deposee = 5.0, isBloquant = false), // non bloquant atteint
            seuilQ(seuilId = 3L, deposee = 2.0)                      // bloquant non atteint
        )
        val liens = mapOf(1L to setOf(10L, 11L), 2L to setOf(12L), 3L to setOf(13L))
        assertEquals(setOf(10L, 11L), SeuilQuantite.matieresBloquees(seuils, liens))
    }

    @Test
    fun `RG4_3 - bloque seulement si plus aucune matiere active a proposer`() {
        assertTrue(SeuilQuantite.aucuneMatiereDisponible(listOf(10L, 11L), setOf(10L, 11L, 99L)))
        assertFalse(SeuilQuantite.aucuneMatiereDisponible(listOf(10L, 11L, 12L), setOf(10L, 11L)))
        // aucune matière retirée par un seuil, ou site sans matière : pas de blocage
        assertFalse(SeuilQuantite.aucuneMatiereDisponible(listOf(10L), emptySet()))
        assertFalse(SeuilQuantite.aucuneMatiereDisponible(emptyList(), setOf(10L)))
    }

    @Test
    fun `RG5_1 - plafond sur une matiere`() {
        val seuils = listOf(seuilQ())
        val liens = mapOf(7L to setOf(10L))
        assertFalse(SeuilQuantite.depassePlafond(seuils, liens, 10L, bd("5"), emptyList()))
        assertTrue(SeuilQuantite.depassePlafond(seuils, liens, 10L, bd("5.01"), emptyList()))
        // matière hors seuil : jamais plafonnée
        assertFalse(SeuilQuantite.depassePlafond(seuils, liens, 20L, bd("100"), emptyList()))
    }

    @Test
    fun `RG5_1 - plafond aussi pour un seuil non bloquant`() {
        val seuils = listOf(seuilQ(isBloquant = false))
        assertTrue(SeuilQuantite.depassePlafond(seuils, mapOf(7L to setOf(10L)), 10L, bd("6"), emptyList()))
    }

    @Test
    fun `RG5_2 - cumul de plusieurs matieres du meme seuil dans le depot`() {
        val seuils = listOf(seuilQ())
        val liens = mapOf(7L to setOf(10L, 11L))
        val depot = listOf(10L to bd("3"), 20L to bd("50")) // 20 : hors seuil, ignorée
        assertTrue(SeuilQuantite.depassePlafond(seuils, liens, 11L, bd("2.5"), depot))
        assertFalse(SeuilQuantite.depassePlafond(seuils, liens, 11L, bd("2"), depot))
    }

    @Test
    fun `RG5 - en modification la ligne de la meme matiere n'est pas comptee deux fois`() {
        val seuils = listOf(seuilQ())
        val liens = mapOf(7L to setOf(10L))
        assertFalse(SeuilQuantite.depassePlafond(seuils, liens, 10L, bd("5"), listOf(10L to bd("4"))))
    }

    @Test
    fun `RG6 - historique depose pris en compte sans erreur d'arrondi`() {
        val seuils = listOf(seuilQ(deposee = 4.5))
        val liens = mapOf(7L to setOf(10L))
        assertFalse(SeuilQuantite.depassePlafond(seuils, liens, 10L, bd("0.5"), emptyList()))
        assertTrue(SeuilQuantite.depassePlafond(seuils, liens, 10L, bd("0.6"), emptyList()))
        // 4,7 + 0,1 + 0,2 = 5 exactement (en double : 5.000000000000001)
        val s2 = listOf(seuilQ(deposee = 4.7))
        assertFalse(SeuilQuantite.depassePlafond(s2, liens + (7L to setOf(10L, 11L)), 10L, bd("0.2"), listOf(11L to bd("0.1"))))
    }

    @Test
    fun `RG7 - matiere dans deux seuils, chacun est respecte`() {
        val seuils = listOf(seuilQ(seuilId = 1L, autorisee = 10.0), seuilQ(seuilId = 2L, autorisee = 5.0, deposee = 3.0))
        val liens = mapOf(1L to setOf(10L), 2L to setOf(10L, 11L))
        assertFalse(SeuilQuantite.depassePlafond(seuils, liens, 10L, bd("2"), emptyList()))
        assertTrue(SeuilQuantite.depassePlafond(seuils, liens, 10L, bd("3"), emptyList()))   // seuil 2 : 2 restants
        // seuil 1 à son tour limitant : 8 > 10 − 9 déposés
        val seuils2 = listOf(seuilQ(seuilId = 1L, autorisee = 10.0, deposee = 9.0), seuilQ(seuilId = 2L, autorisee = 50.0))
        assertTrue(SeuilQuantite.depassePlafond(seuils2, liens, 10L, bd("2"), emptyList()))
    }

    @Test
    fun `cumul local - apresDepot ajoute les quantites du seuil et recalcule l'alerte`() {
        val liens = setOf(10L, 11L)
        val depot = listOf(10L to bd("1.5"), 11L to bd("0.5"), 20L to bd("9"))
        val prevention = SeuilQuantite.apresDepot(seuilQ(deposee = 2.0, messageAtteint = "périmé"), liens, depot)!!
        assertEquals(4.0, prevention.quantiteDeposee!!, 1e-9)
        assertTrue(prevention.isAlerte)
        assertTrue(prevention.isPreventionAtteinte) // 4 >= floor(80 × 5 / 100) = 4
        assertEquals(null, prevention.messageAtteint)

        val atteint = SeuilQuantite.apresDepot(prevention, liens, listOf(10L to bd("1")))!!
        assertEquals(5.0, atteint.quantiteDeposee!!, 1e-9)
        assertFalse(atteint.isAlerte)
        assertTrue(SeuilEvalue.evaluer(atteint, contrat(false), null).bloqueMatieres)
        assertEquals(0, atteint.nbPassagesEffectues)
    }

    @Test
    fun `cumul local - sous la prevention, seuil sans matiere deposee ou seuil passage inchanges`() {
        val sous = SeuilQuantite.apresDepot(seuilQ(), setOf(10L), listOf(10L to bd("1")))!!
        assertTrue(sous.isAlerte)
        assertFalse(sous.isPreventionAtteinte)
        assertEquals(null, SeuilQuantite.apresDepot(seuilQ(), setOf(10L), listOf(20L to bd("1"))))
        assertEquals(null, SeuilQuantite.apresDepot(seuil(), setOf(10L), listOf(10L to bd("1"))))
    }
}
