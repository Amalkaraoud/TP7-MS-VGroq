package com.exemple.assistant.agent;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Garde-fou de presentation applique au texte renvoye par le modele (gpt-oss sur Groq), jamais aux
 * resultats des outils. Trois defauts observes, tous dans la redaction finale et non dans les appels d'outils :
 * 1. le texte ecrit avant les appels d'outil est repete apres les resultats (reponse dupliquee) ;
 * 2. la consigne « JE NE SAIS PAS » est ajoutee a la suite d'une explication utile ;
 * 3. des bribes de raisonnement en anglais s'echappent dans le contenu de la reponse.
 */
final class ReponseNettoyeur {

    static final String INCONNU = "JE NE SAIS PAS";

    // Fin de phrase suivie d'une majuscule, avec ou sans espace (le modele colle parfois les phrases)
    private static final Pattern PHRASES = Pattern.compile(
            "(?<=[.!?])(?=\\s*[A-ZÀ-ÝÉ])|(?<=[0-9a-zàâçéèêëîïôûù])(?=[A-ZÉ][a-zéèàù]{3,})|(?<=[0-9])(?=[A-ZÉ][a-zéèàù])");
    // Mots qui n'existent pas en francais : signe d'un raisonnement interne en anglais
    private static final Pattern ANGLAIS = Pattern.compile(
            "\\b(we|we're|let's|user|need|needs|should|actually|oops|that's|ensure|output|already|responded|the|is|are|was|not|last|line|this|only|gave|answer|response|respond)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern FIN_INCONNU = Pattern.compile("(?:\\s*Je ne sais pas\\.?)?\\s*" + INCONNU + "\\.?\\s*$");

    private static final Pattern NOMBRE = Pattern.compile("-?(?:0|[1-9]\\d*)(?:\\.\\d+)?");

    private ReponseNettoyeur() {
    }

    // Le modele renvoie parfois deux fois de suite exactement la meme phrase
    private static String moitieSiRepete(String texte) {
        int n = texte.length();
        if (n >= 2 && n % 2 == 0 && texte.regionMatches(0, texte, n / 2, n / 2)) {
            String moitie = texte.substring(0, n / 2).strip();
            // Seule une phrase repetee est coupee : « 11 » ou « 1010 » sont des resultats valides
            if (moitie.contains(" ") && moitie.chars().anyMatch(Character::isLetter)) {
                return moitie;
            }
        }
        return texte;
    }

    // Nombre double (« 4242 ») : coupe seulement si un outil a renvoye la moitie et jamais le nombre entier
    private static String nombreRepete(String texte, List<String> resultatsOutils) {
        int n = texte.length();
        if (n == 0 || n % 2 != 0 || !texte.regionMatches(0, texte, n / 2, n / 2)) {
            return texte;
        }
        String moitie = texte.substring(0, n / 2);
        if (!NOMBRE.matcher(moitie).matches()) {
            return texte;
        }
        List<BigDecimal> connus = resultatsOutils.stream()
                .flatMap(r -> NOMBRE.matcher(r).results())
                .map(m -> new BigDecimal(m.group()))
                .toList();
        boolean moitieConnue = connus.stream().anyMatch(v -> v.compareTo(new BigDecimal(moitie)) == 0);
        boolean entierConnu = NOMBRE.matcher(texte).matches()
                && connus.stream().anyMatch(v -> v.compareTo(new BigDecimal(texte)) == 0);
        return moitieConnue && !entierConnu ? moitie : texte;
    }

    static String nettoyer(String brut) {
        return nettoyer(brut, List.of());
    }

    static String nettoyer(String brut, List<String> resultatsOutils) {
        if (brut == null) {
            return "";
        }
        String texte = nombreRepete(moitieSiRepete(brut.strip()), resultatsOutils);
        if (texte.equals(INCONNU)) {
            return texte;
        }
        // 2. « JE NE SAIS PAS » colle apres une vraie reponse
        String sans = FIN_INCONNU.matcher(texte).replaceFirst("").strip();
        if (!sans.isEmpty()) {
            texte = sans;
        }
        // 1 et 3. phrases en double et phrases en anglais
        Set<String> vues = new HashSet<>();
        List<String> lignes = new ArrayList<>();
        for (String ligne : texte.split("\\R", -1)) {
            if (ligne.isBlank()) {
                lignes.add("");
                continue;
            }
            StringBuilder garde = new StringBuilder();
            for (String phrase : PHRASES.split(ligne)) {
                String p = phrase.strip();
                if (p.isEmpty() || ANGLAIS.matcher(p).find() || p.equalsIgnoreCase("Je ne sais pas.")) {
                    continue;
                }
                if (vues.add(p.toLowerCase(Locale.ROOT).replaceAll("[\\s.!?]+$", "").replaceFirst("^[-*]\\s*", ""))) {
                    if (garde.length() > 0) {
                        garde.append(' ');
                    }
                    garde.append(p);
                }
            }
            if (garde.length() > 0) {
                lignes.add(garde.toString());
            }
        }
        String resultat = String.join("\n", lignes).strip();
        return resultat.isEmpty() ? texte : resultat;
    }
}
