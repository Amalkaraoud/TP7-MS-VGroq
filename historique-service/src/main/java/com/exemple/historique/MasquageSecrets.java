package com.exemple.historique;

import org.springframework.boot.actuate.endpoint.SanitizingFunction;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// /actuator/env liste aussi les variables d'environnement du poste (dont une cle d'API) :
// les valeurs sensibles (key, secret, password, token...) sont masquees.
@Configuration
public class MasquageSecrets {

    @Bean
    SanitizingFunction masquerSecrets() {
        return SanitizingFunction.sanitizeValue().ifLikelySensitive();
    }
}
