package com.exemple.historique;

import java.util.List;
import java.util.Locale;

import org.springframework.boot.actuate.endpoint.SanitizingFunction;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// /actuator/env liste aussi les variables d'environnement du poste. Tout est masque,
// sauf les reglages de l'application utiles au TP.
@Configuration
public class MasquageSecrets {

    private static final List<String> VISIBLES = List.of("calcul.", "calculatrice.", "historique.",
            "server.port", "spring.application.name", "spring.grpc.server.port", "eureka.instance.metadata-map.");

    private static final List<String> SENSIBLES = List.of("key", "secret", "password", "token", "credential");

    @Bean
    SanitizingFunction masquerSecrets() {
        return data -> {
            String cle = data.getKey().toLowerCase(Locale.ROOT);
            boolean visible = VISIBLES.stream().anyMatch(cle::startsWith)
                    && SENSIBLES.stream().noneMatch(cle::contains);
            return visible ? data : data.withSanitizedValue();
        };
    }
}
