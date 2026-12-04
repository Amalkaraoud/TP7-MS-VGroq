package com.exemple.assistant.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ReponseNettoyeurTest {

    // Observe avec gpt-oss-120b : le chiffre et la phrase suivante arrivent colles (« 42Je reste ... »)
    @Test
    void separeUnChiffreColleALaPhraseSuivante() {
        assertEquals("42 Je reste a votre disposition.", ReponseNettoyeur.nettoyer("42Je reste a votre disposition."));
    }

    // Observe avec gpt-oss-120b : « 42 » renvoye deux fois de suite
    @Test
    void ramenePremiereMoitieQuandLeTexteEstRepeteTelQuel() {
        assertEquals("42", ReponseNettoyeur.nettoyer("4242"));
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
