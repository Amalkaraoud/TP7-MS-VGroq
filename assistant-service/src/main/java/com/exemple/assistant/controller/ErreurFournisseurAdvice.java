package com.exemple.assistant.controller;

import com.openai.errors.OpenAIServiceException;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

// Erreur du fournisseur du modele : reponse lisible au lieu d'une erreur 500
@RestControllerAdvice
public class ErreurFournisseurAdvice {

    @ExceptionHandler(OpenAIServiceException.class)
    public ResponseEntity<String> fournisseur(OpenAIServiceException e) {
        System.out.println("[assistant-service] fournisseur LLM : HTTP " + e.statusCode());
        boolean quota = e.statusCode() == 429;
        return ResponseEntity.status(quota ? HttpStatus.TOO_MANY_REQUESTS : HttpStatus.BAD_GATEWAY)
                .contentType(MediaType.TEXT_PLAIN)
                .body(quota ? "Quota du modele atteint, reessayez plus tard."
                            : "Le service du modele est indisponible.");
    }
}
