package com.exemple.assistant.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ReponseNettoyeurTest {

    // Observe avec gpt-oss-120b : le chiffre et la phrase suivante arrivent colles (« 42Je reste ... »)
    @Test
    void separeUnChiffreColleALaPhraseSuivante() {
        assertEquals("42 Je reste a votre disposition.", ReponseNettoyeur.nettoyer("42Je reste a votre disposition."));
    }

    // Un nombre ne doit jamais etre modifie, meme si ses deux moities sont identiques
    @Test
    void neModifiePasUnResultatNumerique() {
        for (String nombre : new String[] {"11", "22", "1010", "4242"}) {
            assertEquals(nombre, ReponseNettoyeur.nettoyer(nombre));
        }
    }

    @Test
    void ramenePremiereMoitieQuandUnePhraseEstRepetee() {
        assertEquals("Le total vaut 10.", ReponseNettoyeur.nettoyer("Le total vaut 10.Le total vaut 10."));
    }

    @Test
    void coupeLeNombreDoubleQuandLOutilARenvoyeLaMoitie() {
        assertEquals("42", ReponseNettoyeur.nettoyer("4242", java.util.List.of("[{\"text\":\"42\"}]")));
        assertEquals("3.5", ReponseNettoyeur.nettoyer("3.53.5", java.util.List.of("3.5")));
    }

    @Test
    void gardeLeNombreQuandLOutilLARenvoyeEnEntier() {
        assertEquals("11", ReponseNettoyeur.nettoyer("11", java.util.List.of("11")));
        assertEquals("11", ReponseNettoyeur.nettoyer("11", java.util.List.of("[{\"text\":\"11\"}]", "1")));
    }

    @Test
    void supprimeLaPhraseEnDouble() {
        assertEquals("Le resultat est 10.", ReponseNettoyeur.nettoyer("Le resultat est 10. Le resultat est 10."));
    }

    @Test
    void conserveLeRefusExact() {
        assertEquals("JE NE SAIS PAS", ReponseNettoyeur.nettoyer("JE NE SAIS PAS"));
    }
}
