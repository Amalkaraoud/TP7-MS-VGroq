package com.exemple.assistant;

import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

// Test de demarrage hors ligne : le client MCP est desactive (src/test/resources),
// un ToolCallbackProvider vide le remplace ; aucun appel a Groq n'est fait.
@SpringBootTest
@Import(AssistantServiceApplicationTests.OutilsVides.class)
class AssistantServiceApplicationTests {

    @TestConfiguration
    static class OutilsVides {
        @Bean
        ToolCallbackProvider outilsMcp() {
            return () -> new ToolCallback[0];
        }
    }

    @Test
    void contextLoads() {
    }
}
