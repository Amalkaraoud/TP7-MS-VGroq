package com.exemple.assistant.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

// Verifie, sans appeler Groq, qu'une reponse vide apres un enregistrement ne provoque aucune relance du modele
class GardeReponseTest {

    private static final String OUT_PRODUIT = "Operation n°2 enregistree : produit de 6 et 7 = 42.0";
    private static final String OUT_DIVISION = "Operation n°3 enregistree : division de 7 et 2 = 3.5";

    @Test
    void reponseVideApresEnregistrement_aucuneRelance_confirmationDepuisLeJournal() {
        List<JournalOutils.Appel> journal = new ArrayList<>();
        AtomicInteger appelsModele = new AtomicInteger();
        String reponse = CalculatriceAgent.repondreAvec(message -> {
            appelsModele.incrementAndGet();
            journal.add(new JournalOutils.Appel("enregistrerOperation", "{}", "\"" + OUT_PRODUIT + "\""));
            journal.add(new JournalOutils.Appel("enregistrerOperation", "{}", "[{\"text\":\"" + OUT_DIVISION + "\"}]"));
            return "";
        }, "Enregistre le produit de 6 par 7, puis la division de 7 par 2", journal);

        assertEquals(1, appelsModele.get(), "le modele ne doit pas etre relance apres un enregistrement");
        assertEquals(2, journal.size(), "aucun enregistrement supplementaire");
        assertTrue(reponse.contains("n°2") && reponse.contains("n°3"), reponse);
        assertTrue(reponse.contains("42.0") && reponse.contains("3.5"), reponse);
    }

    @Test
    void reponseVideSansEnregistrement_relance_autorisee() {
        List<JournalOutils.Appel> journal = new ArrayList<>();
        AtomicInteger appelsModele = new AtomicInteger();
        String reponse = CalculatriceAgent.repondreAvec(message -> {
            if (appelsModele.incrementAndGet() == 1) {
                journal.add(new JournalOutils.Appel("somme", "{\"a\":8,\"b\":2}", "10"));
                return "";
            }
            return "10";
        }, "Combien font 8 plus 2 ?", journal);

        assertEquals(2, appelsModele.get());
        assertEquals("10", reponse);
    }
}
