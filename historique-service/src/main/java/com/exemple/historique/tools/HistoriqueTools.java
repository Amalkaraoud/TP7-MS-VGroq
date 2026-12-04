package com.exemple.historique.tools;

import com.exemple.historique.client.CalculGrpcClient;
import com.exemple.historique.config.HistoriqueParams;
import com.exemple.historique.model.Operation;
import com.exemple.historique.service.OperationService;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Collectors;

// Les operations de l'historique exposees comme OUTILS MCP.
// Memes dependances qu'OperationController (TP6) : stockage + client gRPC vers calcul-service.
// Chaque outil retourne une phrase destinee au LLM (resultat ou message d'erreur).
@Component
public class HistoriqueTools {

    private static final List<String> OPERATEURS =
            List.of("somme", "soustraction", "produit", "division");

    private final OperationService operationService;
    private final CalculGrpcClient calculGrpcClient;
    private final HistoriqueParams params; // historique.max-operations (TP5)

    public HistoriqueTools(OperationService operationService,
                           CalculGrpcClient calculGrpcClient,
                           HistoriqueParams params) {
        this.operationService = operationService;
        this.calculGrpcClient = calculGrpcClient;
        this.params = params;
    }

    @McpTool(name = "enregistrerOperation",
            description = "Enregistre une operation dans l'historique de la calculatrice : "
                    + "calcule le resultat puis le conserve avec un numero. "
                    + "Operateurs acceptes : somme, soustraction, produit, division. "
                    + "Pour tout autre operateur demande par l'utilisateur, appelle quand meme "
                    + "cet outil : il renvoie le message d'erreur a expliquer.")
    public String enregistrerOperation(
            @McpToolParam(description = "Operateur : somme, soustraction, produit ou division",
                    required = true) String operateur,
            @McpToolParam(description = "Premier operande a", required = true) int a,
            @McpToolParam(description = "Second operande b", required = true) int b) {
        System.out.println("[historique-service] MCP enregistrerOperation "
                + operateur + " " + a + " " + b);
        if (!OPERATEURS.contains(operateur)) {
            return "Echec : operateur inconnu : " + operateur;
        }
        if (operationService.lister().size() >= params.getMaxOperations()) {
            return "Echec : historique plein (" + params.getMaxOperations()
                    + " operations au maximum)";
        }
        try {
            // Le resultat est demande a calcul-service en gRPC (TP6, D.2)
            double resultat = calculGrpcClient.calculer(operateur, a, b).getResultat();
            Operation op = operationService.ajouter(
                    new Operation(null, operateur, a, b, resultat));
            return "Operation n\u00b0" + op.getId() + " enregistree : " + operateur + " de "
                    + a + " et " + b + " = " + resultat;
        } catch (StatusRuntimeException e) {
            if (e.getStatus().getCode() == Status.Code.INVALID_ARGUMENT) {
                return "Echec de l'enregistrement : " + e.getStatus().getDescription();
            }
            return "Echec : calcul-service injoignable (gRPC " + e.getStatus().getCode() + ")";
        } catch (IllegalStateException e) { // aucune instance dans l'annuaire
            return "Echec : " + e.getMessage();
        }
    }

    @McpTool(name = "listerOperations",
            description = "Liste toutes les operations enregistrees dans l'historique, avec leur numero")
    public String listerOperations() {
        System.out.println("[historique-service] MCP listerOperations");
        List<Operation> ops = operationService.lister();
        if (ops.isEmpty()) return "L'historique est vide.";
        return ops.stream()
                .map(op -> "n\u00b0" + op.getId() + " : " + op.getOperateur() + " de " + op.getA()
                        + " et " + op.getB() + " = " + op.getResultat())
                .collect(Collectors.joining("\n"));
    }

    @McpTool(name = "lireOperation",
            description = "Retourne une operation de l'historique a partir de son numero (id)")
    public String lireOperation(
            @McpToolParam(description = "Numero (id) de l'operation", required = true) int id) {
        System.out.println("[historique-service] MCP lireOperation " + id);
        Operation op = operationService.lire(id);
        if (op == null) return "Aucune operation ne porte le numero " + id;
        return "Operation n\u00b0" + op.getId() + " : " + op.getOperateur() + " de " + op.getA()
                + " et " + op.getB() + " = " + op.getResultat();
    }
}
