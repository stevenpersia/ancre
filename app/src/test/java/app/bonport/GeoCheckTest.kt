package app.bonport

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import app.bonport.data.AppState
import app.bonport.data.Household
import app.bonport.data.Place
import app.bonport.data.Store
import app.bonport.geo.GeoCheck
import app.bonport.geo.GeoCheck.Where
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Filtre des fausses arrivées / faux départs (GPS qui « saute » en intérieur). */
@RunWith(AndroidJUnit4::class)
class GeoCheckTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val home = Place("h", "Maison", 48.85, 2.35, radius = 150)
    private val school = Place("s", "École", 48.86, 2.36, radius = 150)

    @Before
    fun setup() {
        WorkManagerTestInitHelper.initializeTestWorkManager(ctx)
        Store.update {
            AppState().copy(
                myId = it.myId, myName = "Steven",
                household = Household("https://ntfy.sh", "bp-test", "k", 0),
                places = listOf(home, school),
            )
        }
    }

    @Test
    fun classifiesWithAccuracy() {
        // Position précise, bien dedans / bien dehors
        assertEquals(Where.INSIDE, GeoCheck.classify(distance = 40f, accuracy = 20f, radius = 150))
        assertEquals(Where.OUTSIDE, GeoCheck.classify(distance = 400f, accuracy = 30f, radius = 150))
        // Position floue (Wi-Fi / antenne en intérieur) : on ne tranche pas
        assertEquals(Where.UNSURE, GeoCheck.classify(distance = 220f, accuracy = 300f, radius = 150))
        assertEquals(Where.UNSURE, GeoCheck.classify(distance = 160f, accuracy = 40f, radius = 150))
    }

    @Test
    fun arrivalAtPlaceWhereIAlreadyAmIsIgnored() {
        GeoCheck.apply(ctx, home, enter = true, at = 1_000_000L, loc = null)
        assertEquals(1, Store.current.log.count { it.text.contains("Arrivée : Maison") })

        // Rebond du GPS plus tard : Android redit « arrivée à la Maison » alors qu'on n'a pas bougé
        GeoCheck.apply(ctx, home, enter = true, at = 1_000_000L + 3 * 3_600_000L, loc = null)
        assertEquals(1, Store.current.log.count { it.text.contains("Arrivée : Maison") })
    }

    @Test
    fun realTripsStillCount() {
        val h = 3_600_000L
        GeoCheck.apply(ctx, home, enter = true, at = 1 * h, loc = null)
        GeoCheck.apply(ctx, home, enter = false, at = 2 * h, loc = null)
        GeoCheck.apply(ctx, school, enter = true, at = 3 * h, loc = null)
        GeoCheck.apply(ctx, school, enter = false, at = 4 * h, loc = null)
        GeoCheck.apply(ctx, home, enter = true, at = 5 * h, loc = null)
        val texts = Store.current.log.map { it.text }.reversed()
        assertEquals(
            listOf("Arrivée : Maison", "Départ : Maison", "Arrivée : École", "Départ : École", "Arrivée : Maison"),
            texts.map { it.substringAfter(" ").removeSuffix(" (envoyé)") },
        )
        // Second départ de la Maison sans y être revenu : doublon ignoré
        GeoCheck.apply(ctx, home, enter = false, at = 6 * h, loc = null)
        GeoCheck.apply(ctx, home, enter = false, at = 7 * h, loc = null)
        assertEquals(1, Store.current.log.count { it.at > 5 * h })
    }

    @Test
    fun nightBurstOfDeparturesIsIgnored() {
        val h = 3_600_000L
        val canopee = Place("c", "La Canopée des Possibles", 48.80, 2.30)
        val francoise = Place("f", "Françoise", 48.81, 2.31)
        Store.update { it.copy(places = listOf(home, school, canopee, francoise)) }
        // Le soir : on rentre à la maison.
        GeoCheck.apply(ctx, home, enter = true, at = 23 * h, loc = null)
        // La nuit, Android annonce d'un coup des départs de lieux où l'on n'était pas…
        GeoCheck.apply(ctx, canopee, enter = false, at = 24 * h, loc = null)
        GeoCheck.apply(ctx, francoise, enter = false, at = 24 * h, loc = null)
        GeoCheck.apply(ctx, school, enter = false, at = 24 * h, loc = null)
        // …puis une « arrivée » à la maison, où l'on est déjà.
        GeoCheck.apply(ctx, home, enter = true, at = 24 * h, loc = null)
        assertEquals(listOf("Arrivée : Maison"), Store.current.log.map { it.text.substringAfter(" ").removeSuffix(" (envoyé)") })
        assertEquals("Maison", Store.current.myToPlace)
        // Le matin, le vrai départ de la maison compte bien.
        GeoCheck.apply(ctx, home, enter = false, at = 31 * h, loc = null)
        assertEquals(2, Store.current.log.size)
    }

    @Test
    fun firstDepartureCountsWhenNothingIsKnownYet() {
        GeoCheck.apply(ctx, school, enter = false, at = 3_600_000L, loc = null)
        assertEquals(1, Store.current.log.count { it.text.contains("Départ : École") })
    }
}
