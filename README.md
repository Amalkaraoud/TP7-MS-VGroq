# TP7 — Microservices « Calculatrice » agentiques avec Spring AI, MCP et Groq

| | |
|---|---|
| **Auteure** | Amal Karaoud |
| **Établissement** | Faculté des Sciences de Sfax — Département d'informatique et des Communications |
| **Matière** | Architecture MicroServices — filière MPSRCC1 |
| **Enseignantes** | Corinne Amel ZAYANI, Amal ABID |
| **Année universitaire** | 2026-2027 |
| **Environnement** | IntelliJ IDEA 2026.3.0.1, JDK 17, Maven 3.9 |
| **Base de travail** | TP6 (<https://github.com/Amalkaraoud/TP6-MS>) |

## 1. Résumé de la réalisation

Les microservices des TP4 à TP6 (Eureka, Config Server, passerelle, deux instances de `calcul-service`, `historique-service` en gRPC) sont conservés. Le TP7 ajoute :

| Partie | Réalisation | Fichiers |
|---|---|---|
| B | `calcul-service` devient serveur MCP : 4 outils `@McpTool` (`somme`, `soustraction`, `produit`, `division`), limite `calcul.max-operande` relue à chaque appel | `calcul-service/pom.xml`, `calcul-service/.../tools/CalculTools.java` |
| C | `historique-service` devient serveur MCP : 3 outils (`enregistrerOperation`, `listerOperations`, `lireOperation`) qui réutilisent `OperationService` et `CalculGrpcClient` (gRPC) | `historique-service/pom.xml`, `historique-service/.../tools/HistoriqueTools.java` |
| D | Nouveau microservice `assistant-service` (port 8090) : `ChatClient` Spring AI relié à Groq (`openai/gpt-oss-120b`), client MCP vers les deux serveurs, `ChatMemory`, API `GET /chat` et `GET /outils`, Swagger UI, inscription Eureka, client du Config Server | `assistant-service/` |
| F | Route `assistant-service` dans Swagger UI de la passerelle ; connexions MCP via la passerelle puis mode `STATELESS` | `gateway-service/src/main/resources/application.yml`, dépôt de configuration |

Dépôt de configuration (`calculatrice-config-repo.zip`, avec son dossier `.git`) — commits du TP7 :

| Commit | Contenu |
|---|---|
| Serveur MCP de calcul-service | `spring.ai.mcp.server.*` dans `calcul-service.properties` |
| Serveur MCP d'historique-service | `spring.ai.mcp.server.*` dans `historique-service.properties` |
| Configuration d'assistant-service | nouveau `assistant-service.properties` : base-url Groq, modèle, température, URL des deux serveurs MCP |

Versions : Spring Boot 4.0.9, Spring Cloud 2025.1.2, Spring gRPC 1.0.3, Spring AI 2.0.3 (BOM `spring-ai-bom`), springdoc 3.0.3.

## 2. Architecture et ports

| Programme | Port | Rôle |
|---|---|---|
| eureka-service | 8761 | Annuaire |
| config-service | 9999 | Serveur de configuration (dépôt Git `calculatrice-config-repo`) |
| calcul-service (instances 1 et 2) | 8081 / 9091 et 8083 / 9093 | REST, gRPC, MCP (`POST /mcp`) |
| historique-service | 8082 | REST, client gRPC, MCP (`POST /mcp`) |
| assistant-service | 8090 | Agent IA (`GET /chat`, `GET /outils`) |
| gateway-service | 8888 | Passerelle, routes dynamiques |

Chemin de « enregistre dans l'historique la somme de 8 et 2 » : Swagger UI → passerelle → `assistant-service` → Groq (HTTPS, demande d'appel de l'outil `enregistrerOperation`) → `tools/call` MCP vers `historique-service` → `CalculGrpcClient` (instances lues dans Eureka, port gRPC lu dans la métadonnée `grpc.port`) → gRPC vers une instance de `calcul-service` → `OperationService.ajouter` → résultat renvoyé à Groq → réponse rédigée.

## 3. Configuration, lancement, reproduction

### 3.1 Clé d'API Groq (jamais dans le dépôt)

La clé est lue par `assistant-service/src/main/resources/application.properties` dans la variable d'environnement `GROQ_API_KEY` (`spring.ai.openai.api-key=${GROQ_API_KEY}`). Elle n'apparaît dans aucun fichier du dépôt ni du dépôt de configuration (le préfixe des clés Groq ne figure nulle part dans le dépôt).

Dans IntelliJ : *Run > Edit Configurations… > Assistant-8090 > Environment variables* : `GROQ_API_KEY=<votre clé>`, ou variable d'environnement Windows définie avant le démarrage de l'IDE. En ligne de commande : `set GROQ_API_KEY=...` (Windows) ou `export GROQ_API_KEY=...`.

### 3.2 Dépôt de configuration

Décompresser `calculatrice-config-repo.zip` à la racine du projet (à côté de `pom.xml`) : le dossier `calculatrice-config-repo/` (avec `.git`) est le dépôt servi par `config-service`. Par défaut `config-service` lit `file:./calculatrice-config-repo`, relatif au répertoire de lancement ; la variable d'environnement `CONFIG_REPO_URI` permet de donner un autre chemin absolu (`file:///C:/...`).

### 3.3 Lancement dans IntelliJ

Ouvrir le `pom.xml` racine, recharger Maven, puis lancer dans l'ordre : `eureka-service` → `config-service` → `calcul-service` (8081, puis une seconde instance avec `--server.port=8083 --spring.grpc.server.port=9093`) → `historique-service` → `assistant-service` → `gateway-service`.

### 3.4 Lancement en ligne de commande

```
mvn clean package -DskipTests
java -jar eureka-service/target/eureka-service-0.0.1-SNAPSHOT.jar
java -jar config-service/target/config-service-0.0.1-SNAPSHOT.jar
java -jar calcul-service/target/calcul-service-0.0.1-SNAPSHOT.jar
java -jar calcul-service/target/calcul-service-0.0.1-SNAPSHOT.jar --server.port=8083 --spring.grpc.server.port=9093
java -jar historique-service/target/historique-service-0.0.1-SNAPSHOT.jar
java -jar assistant-service/target/assistant-service-0.0.1-SNAPSHOT.jar
java -jar gateway-service/target/gateway-service-0.0.1-SNAPSHOT.jar
```

(avec `GROQ_API_KEY` définie dans l'environnement du processus `assistant-service`).

### 3.5 Vérifications rapides

| Vérification | URL | Attendu |
|---|---|---|
| Outils MCP découverts | `http://localhost:8090/outils` | `division, produit, somme, soustraction, enregistrerOperation, lireOperation, listerOperations` (ordre variable) |
| Configuration de l'agent | `http://localhost:9999/assistant-service/default` | deux sources : `assistant-service.properties`, `application.properties` |
| Swagger de l'agent | `http://localhost:8090/swagger-ui.html` | `GET /chat`, `GET /outils` |
| Agent via la passerelle | `http://localhost:8888/assistant-service/chat?question=...` | réponse en français |

## 4. Réponses aux questions

### Partie A

1. Une description vide ou trompeuse rend l'outil inutilisable ou dangereux : le LLM choisit un outil d'après son seul nom et sa description. Avec « additionne deux nombres » pour `division`, il appellerait `division` pour une addition et renverrait un résultat faux avec assurance.
2. (a) Fiabilité : un LLM produit la suite de mots la plus probable, il peut se tromper sur un calcul même simple. (b) Rôle des microservices : le calcul et le stockage appartiennent à `calcul-service` et `historique-service` (limites, règles, traces, historique cohérent) ; si le LLM calculait lui-même, les microservices ne seraient plus consultés.
3. Non, les clients REST et gRPC ne sont pas affectés : `/mcp` est un troisième point d'entrée sur le même Tomcat, sans modification du contrôleur ni du service gRPC. Avantage : on ajoute un nouveau type de client sans toucher aux existants, la logique métier (`Calculatrice`) étant écrite une seule fois.
4. C'est `historique-service` qui appelle `calcul-service`, en gRPC avec `CalculGrpcClient` (instances trouvées dans Eureka, tour de rôle, port `grpc.port`). Sans Groq, il resterait un microservice Spring Boot inscrit dans Eureka avec une API vide : il ne comprend plus les questions ni ne choisit d'outil.
5. Dans le dépôt : nom du serveur MCP, URL des serveurs MCP, nom du modèle, adresse de l'API Groq, température (non secrets, modifiables par un commit). Jamais dans le dépôt : la clé d'API Groq, car le dépôt est lisible par quiconque atteint `config-service` ou la passerelle ; elle reste dans l'environnement du processus.

### Partie B

- **B.1.** Point commun : les trois classes sont des adaptateurs qui traduisent un protocole (HTTP, gRPC, MCP) vers les mêmes méthodes Java de `Calculatrice` et appliquent la même limite `calcul.max-operande`. Distinction : protocole, forme des entrées/sorties et gestion des erreurs (statut HTTP 400, statut gRPC `INVALID_ARGUMENT`, exception d'outil lue par le LLM). Les `@McpTool` ne sont pas sur le contrôleur pour séparer les responsabilités : le contrôleur porte des annotations et des types HTTP (`ResponseEntity`), et les descriptions d'outils destinées au LLM sont un contrat distinct de celui de l'API REST, qu'elles ne doivent pas faire évoluer.
- **B.2.** Le message est lu par le LLM, qui l'explique à l'utilisateur. Retourner -1 ou 0 serait pris pour un vrai résultat (0 est le résultat de 0/5) ; un message en clair (« Division par 0 impossible ») est une erreur d'outil explicite que le LLM peut reformuler sans l'inventer.
- **B.3.** Procédure : porter `calcul.max-operande` à 5000 dans le dépôt (commit) et envoyer `POST /actuator/refresh` à l'instance 8081 ; les trois points d'entrée (REST, gRPC, MCP) relisent la limite dans l'`Environment` à chaque appel, donc acceptent 3000 + 1 sans redémarrage. Pour n'écrire la limite qu'une fois : déplacer la vérification dans `Calculatrice` (ou dans une classe `@ConfigurationProperties` partagée, comme `HistoriqueParams`) ; les trois adaptateurs n'ont alors plus qu'à traduire l'exception.

### Partie C

- **C.1.** Lignes communes : vérification de l'opérateur, appel `calculGrpcClient.calculer(...)`, `operationService.ajouter(...)`, traitement des `StatusRuntimeException` et de `IllegalStateException`. On évite la duplication en déplaçant « vérifier + calculer + ajouter » dans `OperationService` (ou un service dédié) : le contrôleur et l'outil ne gardent que la traduction du résultat (statut HTTP ou phrase).
- **C.2.** C'est `historique-service` qui doit garantir que le résultat enregistré est juste : si l'agent calculait puis enregistrait la valeur obtenue, une valeur erronée (venant du LLM, qui doit transmettre le résultat) pourrait être stockée. En faisant calculer le microservice au moment de l'enregistrement, le résultat stocké est celui du service de calcul.

### Partie D

- **D.1.** Question 5 : Swagger UI → passerelle (Eureka : instances d'`ASSISTANT-SERVICE`) → `assistant-service` → HTTPS vers Groq (demande d'appel `enregistrerOperation`) → `tools/call` MCP (`POST :8082/mcp`) → `historique-service` → consultation d'Eureka (instances de `calcul-service`, métadonnée `grpc.port`) → gRPC vers `calcul-service` (trace dans la console) → `OperationService` → réponse remontant jusqu'à Groq, puis à Swagger UI. La question 6 nécessite 3 allers-retours vers Groq : un par appel d'outil (deux enregistrements successifs, le modèle ne demandant qu'un outil à la fois) plus un pour la réponse finale, soit 3 requêtes (2 demandes d'outil + 1 réponse).
- **D.2.** Les traces MCP `somme` n'apparaissent que dans la console de l'instance 8081 : l'URL du serveur MCP est écrite en dur (`localhost:8081`) et le client MCP ne consulte pas Eureka. Les traces gRPC alternent entre 8081 et 8083 : `CalculGrpcClient` interroge Eureka et applique un tour de rôle. Le TP6 (D.4) montrait déjà cette alternance ; la différence tient à `assistant-service.properties` (adresses fixes) face à `CalculGrpcClient` (découverte dynamique).
- **D.3.** Avec `conversation=autre`, l'agent ne connaît pas « le résultat de la première » : la mémoire est indexée par `conversationId`, chaque conversation est indépendante. Pour que la mémoire survive à un redémarrage, il faut un `ChatMemoryRepository` persistant (JDBC par exemple) à la place de la mémoire vive.
- **D.4.** Sans la phrase « tu ne calcules jamais toi-même », le modèle peut répondre directement « 10 » sans appeler l'outil : aucune trace dans `calcul-service`. C'est le prompt système qui impose le passage par les microservices.

### Partie E

- **E.1.** La question 2 provoque 2 requêtes HTTP vers Groq (la demande d'appel d'outil, puis la réponse finale). La question 1 en provoque une seule, sans outil. La seconde requête de la question 2 contient en plus le message de l'assistant avec la demande d'appel et le message de résultat de l'outil (`10`).
- **E.2.** La définition de chaque outil est envoyée à chaque requête : avec des centaines d'outils, le prompt devient long (coût en jetons, latence, quotas) et la qualité du choix de l'outil par le LLM diminue (confusions entre outils proches).

### Partie F

- **F.1.** `http://localhost:8081` (D.4) est une adresse figée, comme la route du TP4 en E.2 ; `http://localhost:8888/calcul-service` (F.2) joue le rôle de `lb://CALCUL-SERVICE` : c'est la passerelle (Spring Cloud Gateway avec Eureka et LoadBalancer) qui répartit la charge pour MCP, là où `LoadBalancer` le faisait pour OpenFeign (TP4) et `CalculGrpcClient` pour gRPC (TP6).
- **F.2.** Les sessions peuvent être conservées avec une affinité de session (*sticky session*) dans la passerelle : toutes les requêtes d'un client vont à la même instance. Inconvénient : répartition de charge moins équilibrée et perte de la session si l'instance s'arrête.
- **F.3.** Un refresh ne change que ce qui est relu à l'exécution (`@RefreshScope`, `@ConfigurationProperties`, niveaux de journalisation, `Environment`). Les objets créés une seule fois au démarrage (serveur MCP, connexions du client MCP, mode STATELESS) exigent un redémarrage.

### Questions de synthèse

1. Tableau A.3 : le client (humain / agent) se voit en D.8 et F ; les programmes (7) en D.7 ; les dépendances Maven en B.1, C.1, D.2 ; la configuration en B.3, C.3, D.4 ; l'API MCP en B.2, C.2 ; la découverte des outils en D.7 (`/outils`) ; la décision du LLM en D.8 ; la mémoire en D.8 (question 9) et D.3 ; les erreurs en D.8 (questions 4 et 7) ; la dépendance à Groq en D.1 et D.8.
2. Trajet de `GET :8888/assistant-service/chat?question=Enregistre la somme de 1 et 2` : Swagger UI → passerelle (Eureka : instances d'ASSISTANT-SERVICE) → assistant-service (REST) → Groq (HTTPS) → assistant-service → `historique-service` (`tools/call` MCP, HTTP) → Eureka (instances de calcul-service) → `calcul-service` (gRPC) → réponse gRPC → `OperationService` → réponse MCP → Groq (HTTPS, résultat de l'outil) → texte final → assistant-service → passerelle → Swagger UI.
3. REST (TP3) : client Swagger UI/Postman, contrat = API REST/OpenAPI, adresse écrite ou passée par la passerelle ; OpenFeign (TP4) : client historique-service, contrat = interface Feign, adresse par Eureka et LoadBalancer ; gRPC (TP6) : client historique-service, contrat = `calcul.proto`, adresse par Eureka (port `grpc.port` des métadonnées) ; MCP (TP7) : client assistant-service, contrat = descriptions des outils (`tools/list`), adresse écrite en dur (D.4) ou celle de la passerelle (F.2).
4. En commun avec `historique-service` : Spring Boot, Eureka, client du Config Server, Actuator (`/actuator/refresh`), Swagger UI, fichier `{nom}.properties` dans le dépôt, route dynamique de la passerelle. Différences : Spring AI (OpenAI vers Groq, client MCP) au lieu de gRPC/Lombok, clé dans l'environnement, aucune logique métier. Deux instances derrière la passerelle sont possibles, mais chaque instance aurait sa propre mémoire de conversation (mémoire vive) : il faudrait un `ChatMemoryRepository` JDBC partagé.
5. Prompt système : trop faible, le modèle calcule lui-même (pas de trace dans calcul-service). Description d'outil : trompeuse, le modèle choisit le mauvais outil. Température : trop haute, appels d'outils malformés ou réponses variables pour la même question.
6. Impossibles : un résultat de calcul faux, une opération enregistrée avec un résultat incorrect (calculé par `calcul-service`). Possibles : choix d'un mauvais outil ou de mauvais paramètres, non-appel d'outil, mauvaise interprétation de la question, reformulation fautive de la réponse.
7. L'agent appelle `calcul-service` et `historique-service` par MCP ; `historique-service` appelle `calcul-service` par gRPC et reçoit l'adresse d'Eureka. L'agent n'a besoin ni d'OpenFeign ni de gRPC car il ne parle que MCP. Une question qui enregistre une opération traverse HTTPS (Groq), HTTP/MCP et gRPC, auxquels s'ajoute REST (passerelle → agent) : 4 protocoles.
8. Risques : la clé publiée sur GitHub peut être utilisée par des tiers (quotas consommés, usage frauduleux) et reste dans l'historique Git. En production : Config Server avec chiffrement `{cipher}` ou Vault. Elle n'est pas dans `calculatrice-config-repo` car ce dépôt est lisible par tous ceux qui atteignent le serveur de configuration.
9. Les canaux (REST, web, Telegram, Discord) appellent tous `CalculatriceAgent.repondre(conversationId, question)` ; l'agent, les serveurs MCP et les microservices ignorent le canal d'origine.
10. Voir la section 3.4.
11. Propriétés ajoutées — `calcul-service.properties` et `historique-service.properties` : `spring.ai.mcp.server.*` (redémarrage) ; `assistant-service.properties` : `spring.ai.openai.base-url`, `spring.ai.openai.chat.model`, `spring.ai.openai.chat.temperature`, `spring.ai.mcp.client.*` (redémarrage) ; `logging.level.org.springframework.ai` (simple refresh, E.1) ; `spring.ai.mcp.server.protocol=STATELESS` (redémarrage) ; jamais dans le dépôt : `GROQ_API_KEY`.
