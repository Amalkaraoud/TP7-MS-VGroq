package com.exemple.assistant.agent;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.stereotype.Service;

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
                        Pour enregistrer, lister ou relire des operations, utilise les
                        outils de l'historique. Si une question ne concerne ni les
                        calculs ni l'historique, reponds exactement : JE NE SAIS PAS,
                        sauf pour une salutation ou une question sur tes capacites :
                        presente-toi alors en une phrase.
                        Quand un outil renvoie une erreur, explique-la a l'utilisateur
                        sans l'inventer, en francais, sans ajouter JE NE SAIS PAS.
                        """)
                // gpt-oss renvoie son raisonnement (reasoning_content). Par defaut Spring AI le rejoue
                // dans le message assistant du tour suivant, et Groq refuse ce champ (400). On desactive le rejeu.
                .defaultOptions(OpenAiChatOptions.builder().replayReasoningContent(false))
                // Partie E : SimpleLoggerAdvisor journalise (niveau DEBUG) chaque requete envoyee au modele
                // et chaque reponse (demandes d'appel d'outil comprises)
                .defaultAdvisors(MessageChatMemoryAdvisor.builder(chatMemory).build(), new SimpleLoggerAdvisor())
                .defaultToolCallbacks(outils)
                .build();
    }

    // Une question dans une conversation donnee : meme id = le LLM "se souvient".
    public String repondre(String conversationId, String question) {
        String brut = poser(conversationId, question);
        // gpt-oss s'arrete parfois apres un premier appel d'outil avec un message vide : on relance dans la
        // meme conversation (la memoire contient les appels deja faits) pour terminer la demande.
        for (int essai = 0; essai < 2 && (brut == null || brut.isBlank()); essai++) {
            brut = poser(conversationId, "Ta reponse precedente etait vide. Termine la demande precedente : "
                    + "appelle les outils qui manquent sans refaire ceux deja executes, puis reponds.");
        }
        // Garde-fou de presentation : doublons, « JE NE SAIS PAS » parasite, raisonnement en anglais
        return ReponseNettoyeur.nettoyer(brut);
    }

    private String poser(String conversationId, String message) {
        return chatClient.prompt()
                .user(message)
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
                .call()
                .content();
    }
}
