package com.exemple.assistant.agent;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class CalculatriceAgent {

    private final ChatClient chatClient;

    // Parametres = beans crees par Spring AI (auto-configuration) :
    // builder (relie a Groq), chatMemory (memoire vive), outils (7 outils MCP)
    public CalculatriceAgent(ChatClient.Builder builder,
                             ChatMemory chatMemory,
                             ToolCallbackProvider outils) {
        this.chatClient = builder
                .defaultSystem("""
                        Tu es l'assistant de la calculatrice. Tu reponds en francais,
                        brievement. Pour TOUT calcul (somme, soustraction, produit,
                        division), tu dois obligatoirement utiliser les outils fournis :
                        tu ne calcules jamais toi-meme, meme si le calcul est simple.
                        Un simple calcul se fait uniquement avec les outils somme,
                        soustraction, produit et division, sans rien enregistrer.
                        N'utilise l'outil enregistrerOperation que si l'utilisateur
                        demande explicitement d'enregistrer une operation.
                        Pour enregistrer, lister ou relire des operations, utilise les
                        outils de l'historique. Si une question ne concerne ni les
                        calculs ni l'historique, reponds exactement : JE NE SAIS PAS,
                        sauf pour une salutation ou une question sur tes capacites :
                        presente-toi alors en une phrase.
                        Quand un outil renvoie une erreur, explique-la a l'utilisateur
                        sans l'inventer, en francais, sans ajouter JE NE SAIS PAS.
                        Reponds uniquement a la derniere question de l'utilisateur, sans
                        reprendre les reponses precedentes.
                        Apres avoir enregistre des operations, confirme uniquement celles
                        que tu viens d'enregistrer (numero, operation, resultat) et ne
                        relis pas l'historique, sauf si l'utilisateur le demande.
                        """)
                // gpt-oss renvoie son raisonnement (reasoning_content). Par defaut Spring AI le rejoue
                // dans le message assistant du tour suivant, et Groq refuse ce champ (400). On desactive le rejeu.
                .defaultOptions(OpenAiChatOptions.builder().replayReasoningContent(false))
                // Partie E : SimpleLoggerAdvisor journalise (niveau DEBUG) chaque requete envoyee au modele
                // et chaque reponse (demandes d'appel d'outil comprises)
                .defaultAdvisors(MessageChatMemoryAdvisor.builder(chatMemory).build(), new SimpleLoggerAdvisor())
                .defaultToolCallbacks(new JournalOutils(outils))
                .build();
    }

    // Une question dans une conversation donnee : meme id = le LLM "se souvient".
    public String repondre(String conversationId, String question) {
        List<JournalOutils.Appel> journal = JournalOutils.ouvrir();
        try {
            return repondreAvec(message -> poser(conversationId, message), question, journal);
        } finally {
            JournalOutils.fermer();
        }
    }

    // Logique de garde, isolee pour pouvoir etre testee sans appeler Groq.
    static String repondreAvec(Function<String, String> poseur, String question, List<JournalOutils.Appel> journal) {
        String brut = poseur.apply(question);
        // gpt-oss s'arrete parfois avec un message vide apres des appels d'outils. On ne relance le modele que si
        // aucun enregistrement n'a ete execute : relancer apres un enregistrement pourrait l'enregistrer deux fois.
        for (int essai = 0; essai < 2 && vide(brut) && !ecritureFaite(journal); essai++) {
            brut = poseur.apply("Ta reponse precedente etait vide. Reponds a la question precedente.");
        }
        if (vide(brut) && ecritureFaite(journal)) {
            brut = confirmation(journal);
        }
        // Garde-fou de presentation : doublons, « JE NE SAIS PAS » parasite, raisonnement en anglais
        return ReponseNettoyeur.nettoyer(brut, journal.stream().map(JournalOutils.Appel::sortie).toList());
    }

    private static boolean vide(String s) {
        return s == null || s.isBlank();
    }

    private static boolean ecritureFaite(List<JournalOutils.Appel> journal) {
        return journal.stream().anyMatch(JournalOutils.Appel::estEnregistrement);
    }

    private static final Pattern ENREGISTREMENT = Pattern.compile("Operation n\\W?\\d+ enregistree : [^\"\\\\\\]}]*");

    // Confirmation des seuls enregistrements reellement executes (texte renvoye par l'outil)
    private static String confirmation(List<JournalOutils.Appel> journal) {
        return journal.stream().filter(JournalOutils.Appel::estEnregistrement)
                .map(a -> {
                    Matcher m = ENREGISTREMENT.matcher(a.sortie());
                    return m.find() ? m.group().strip() : a.sortie();
                })
                .collect(Collectors.joining("\n"));
    }

    private String poser(String conversationId, String message) {
        return chatClient.prompt()
                .user(message)
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
                .call()
                .content();
    }
}
