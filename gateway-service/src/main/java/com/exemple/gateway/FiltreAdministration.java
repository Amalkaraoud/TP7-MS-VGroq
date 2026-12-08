package com.exemple.gateway;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.server.PathContainer;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;

import reactor.core.publisher.Mono;

// La passerelle ne relaie ni le serveur de configuration ni les points Actuator des services.
// L'administration (refresh, env) se fait sur le port propre de chaque service.
@Component
public class FiltreAdministration implements WebFilter {

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        // Segments decodes et sans parametres de matrice, segments vides ignores
        List<String> segments = exchange.getRequest().getPath().pathWithinApplication().elements().stream()
                .filter(PathContainer.PathSegment.class::isInstance)
                .map(e -> ((PathContainer.PathSegment) e).valueToMatch())
                .filter(s -> !s.isEmpty())
                .toList();
        boolean interdit = segments.stream().anyMatch(s -> s.equals(".") || s.equals(".."))
                || (!segments.isEmpty() && segments.get(0).equalsIgnoreCase("config-service"))
                || (segments.size() > 1 && segments.get(1).equalsIgnoreCase("actuator"));
        if (interdit) {
            exchange.getResponse().setStatusCode(HttpStatus.NOT_FOUND);
            return exchange.getResponse().setComplete();
        }
        return chain.filter(exchange);
    }
}
