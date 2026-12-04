package com.exemple.assistant.agent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.definition.ToolDefinition;

/**
 * Enveloppe les outils MCP pour garder, pour la question en cours, la liste des outils effectivement executes.
 * Sert a une seule chose : si le modele renvoie un message vide apres un enregistrement deja effectue, l'agent
 * ne relance JAMAIS le modele (il pourrait enregistrer une seconde fois) et confirme les enregistrements
 * reellement faits a partir de ce journal.
 */
final class JournalOutils implements ToolCallbackProvider {

    record Appel(String outil, String entree, String sortie) {
        boolean estEnregistrement() {
            return outil.contains("enregistrerOperation");
        }
    }

    private static final ThreadLocal<List<Appel>> COURANT = new ThreadLocal<>();

    private final ToolCallbackProvider delegue;

    JournalOutils(ToolCallbackProvider delegue) {
        this.delegue = delegue;
    }

    static List<Appel> ouvrir() {
        List<Appel> journal = new ArrayList<>();
        COURANT.set(journal);
        return journal;
    }

    static void fermer() {
        COURANT.remove();
    }

    @Override
    public ToolCallback[] getToolCallbacks() {
        return Arrays.stream(delegue.getToolCallbacks()).map(JournalOutils::envelopper).toArray(ToolCallback[]::new);
    }

    private static ToolCallback envelopper(ToolCallback d) {
        return new ToolCallback() {
            @Override
            public ToolDefinition getToolDefinition() {
                return d.getToolDefinition();
            }

            @Override
            public String call(String entree) {
                return noter(entree, d.call(entree));
            }

            @Override
            public String call(String entree, ToolContext contexte) {
                return noter(entree, d.call(entree, contexte));
            }

            private String noter(String entree, String sortie) {
                List<Appel> journal = COURANT.get();
                if (journal != null) {
                    journal.add(new Appel(d.getToolDefinition().name(), entree, sortie));
                }
                return sortie;
            }
        };
    }
}
