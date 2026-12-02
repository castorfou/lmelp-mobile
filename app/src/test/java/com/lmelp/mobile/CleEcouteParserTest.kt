package com.lmelp.mobile

import com.lmelp.mobile.data.ecoute.CleEcoute
import com.lmelp.mobile.data.ecoute.CleEcouteValidation
import com.lmelp.mobile.data.ecoute.parseLienEcoute
import com.lmelp.mobile.data.ecoute.validerCleEcoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Issue #198 : lien lmelp://ecoute?base=<adresse>&cle=<clé> du QR code de lmelp
 * (contrat #195), et même validation pour la saisie manuelle.
 */
class CleEcouteParserTest {

    private val cle = "Q3xk9_aZ-0pLmN4rT8vW2yB6dF1hJ5sU" // pragma: allowlist secret (fausse clé de test)

    private fun valide(base: String, cle: String) = CleEcouteValidation.Valide(CleEcoute(base, cle))

    @Test
    fun `lien du QR code avec parametres encodes`() = assertEquals(
        valide("https://lmelp-streaming.exemple.fr", cle),
        parseLienEcoute("lmelp://ecoute?base=https%3A%2F%2Flmelp-streaming.exemple.fr&cle=$cle")
    )

    @Test
    fun `ordre des parametres indifferent et slash final retire`() = assertEquals(
        valide("https://lmelp-streaming.exemple.fr", cle),
        parseLienEcoute("lmelp://ecoute?cle=$cle&base=https%3A%2F%2Flmelp-streaming.exemple.fr%2F")
    )

    @Test
    fun `cle absente`() = assertTrue(
        parseLienEcoute("lmelp://ecoute?base=https%3A%2F%2Flmelp-streaming.exemple.fr")
            is CleEcouteValidation.Invalide
    )

    @Test
    fun `adresse absente`() = assertTrue(
        parseLienEcoute("lmelp://ecoute?cle=$cle") is CleEcouteValidation.Invalide
    )

    @Test
    fun `adresse en http refusee`() = assertEquals(
        CleEcouteValidation.Invalide("L'adresse doit commencer par https://"),
        parseLienEcoute("lmelp://ecoute?base=http%3A%2F%2Flmelp-streaming.exemple.fr&cle=$cle")
    )

    @Test
    fun `autre hote que ecoute n'est pas un lien de cle`() =
        assertNull(parseLienEcoute("lmelp://autre?base=https%3A%2F%2Fx.fr&cle=$cle"))

    @Test
    fun `autre schema n'est pas un lien de cle`() =
        assertNull(parseLienEcoute("https://ecoute?base=https%3A%2F%2Fx.fr&cle=$cle"))

    @Test
    fun `lien mal forme`() = assertTrue(parseLienEcoute("lmelp://ecoute?base=%ZZ&cle=x") is CleEcouteValidation.Invalide)

    @Test
    fun `saisie manuelle avec espaces autour`() = assertEquals(
        valide("https://lmelp-streaming.exemple.fr", cle),
        validerCleEcoute("  https://lmelp-streaming.exemple.fr/ ", " $cle ")
    )

    @Test
    fun `saisie manuelle cle vide`() = assertEquals(
        CleEcouteValidation.Invalide("Clé manquante"),
        validerCleEcoute("https://lmelp-streaming.exemple.fr", "  ")
    )

    @Test
    fun `saisie manuelle adresse sans hote`() = assertTrue(
        validerCleEcoute("https://", cle) is CleEcouteValidation.Invalide
    )

    @Test
    fun `cle de longueur inattendue acceptee`() = assertEquals(
        valide("https://lmelp-streaming.exemple.fr", "courte"),
        validerCleEcoute("https://lmelp-streaming.exemple.fr", "courte")
    )
}
