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
| **Conformité à l'énoncé** | une ligne par exigence, avec sa preuve : [section 6](#6-conformité-à-lénoncé-exigence-par-exigence) |

## 1. Résumé de la réalisation

Les microservices des TP4 à TP6 (Eureka, Config Server, passerelle, deux instances de `calcul-service`, `historique-service` en gRPC) sont conservés. Le TP7 ajoute :

| Partie | Réalisation | Fichiers |
|---|---|---|
| B | `calcul-service` devient serveur MCP : 4 outils `@McpTool` (`somme`, `soustraction`, `produit`, `division`), limite `calcul.max-operande` relue à chaque appel | `calcul-service/pom.xml`, `calcul-service/.../tools/CalculTools.java` |
| C | `historique-service` devient serveur MCP : 3 outils (`enregistrerOperation`, `listerOperations`, `lireOperation`) qui réutilisent `OperationService` et `CalculGrpcClient` (gRPC) | `historique-service/pom.xml`, `historique-service/.../tools/HistoriqueTools.java` |
| D | Nouveau microservice `assistant-service` (port 8090) : `ChatClient` Spring AI relié à Groq (`openai/gpt-oss-120b`, modèle de repli `openai/gpt-oss-20b`), client MCP vers les deux serveurs, `ChatMemory`, API `GET /chat` et `GET /outils`, Swagger UI, inscription Eureka, client du Config Server | `assistant-service/` |
| D | Garde de présentation de l'agent : `ReponseNettoyeur` supprime les doublons de texte, le « JE NE SAIS PAS » parasite et le raisonnement anglais éventuellement renvoyé par le modèle ; `JournalOutils` note les outils réellement exécutés pendant une question ; si Groq renvoie un message vide, `CalculatriceAgent` ne relance le modèle que si aucun enregistrement n'a eu lieu, sinon il confirme les enregistrements faits d'après ce journal (jamais de second enregistrement) ; test `GardeReponseTest` | `assistant-service/.../agent/{ReponseNettoyeur,JournalOutils,CalculatriceAgent}.java`, `assistant-service/src/test/.../GardeReponseTest.java` |
| F | Route `assistant-service` dans Swagger UI de la passerelle ; connexions MCP via la passerelle puis mode `STATELESS` | `gateway-service/src/main/resources/application.yml`, dépôt de configuration |

Dépôt de configuration (`calculatrice-config-repo.zip`, avec son dossier `.git`) — commits du TP7 :

| Étape | Commit | Contenu |
|---|---|---|
| B.3 | Serveur MCP de calcul-service | `spring.ai.mcp.server.*` dans `calcul-service.properties` |
| C.3 | Serveur MCP d'historique-service | `spring.ai.mcp.server.*` dans `historique-service.properties` |
| D.4 | Configuration d'assistant-service | nouveau `assistant-service.properties` : base-url Groq, modèle, température, connexions MCP |
| E.1 | Traces DEBUG du client Spring AI, puis retour au niveau INFO | `logging.level.org.springframework.ai` (appliqué par `POST /actuator/refresh`) |
| D.1 (modèle) | `ab32139` : retour à `openai/gpt-oss-120b` ; `03672ed` puis `3d5fe44` : `openai/gpt-oss-20b` | `spring.ai.openai.chat.model` : le quota gratuit de `gpt-oss-120b` (200 000 jetons par jour) est de nouveau atteint ; la démonstration finale (D.8, D.2, D.4, F) tourne sur `gpt-oss-20b`, modèle cité à l'étape D.1 (voir [4.11](#411-d1--choix-du-modèle)) |
| B.3 (question) | `e55adda` puis `6889b15` | `calcul.max-operande=5000` puis retour à `2000` (question B.3, preuve en [4.10](#410-prérequis-b3-b4-et-c3)) |
| F.2 | assistant-service : serveurs MCP joints via la passerelle ; Serveurs MCP en mode STATELESS ; endpoint MCP explicite derrière la passerelle | `connections.*.url/endpoint` (`assistant-service.properties`), `spring.ai.mcp.server.protocol=STATELESS` (`calcul-service.properties`, `historique-service.properties`) |

Deux commits intermédiaires (`include_reasoning`, retiré ensuite) concernent le refus par Groq du champ `reasoning_content` rejoué par Spring AI ; la correction définitive est dans le code (`OpenAiChatOptions.replayReasoningContent(false)`).

Rejeu des scénarios : le fichier `http/scenarios.http` contient toutes les requêtes de la démonstration pour le client HTTP d'IntelliJ.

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

### 3.6 Reproduire les résultats de la démonstration

1. Décompresser `calculatrice-config-repo.zip` (configuration livrée, dernier commit `3d5fe44`) et démarrer les sept programmes comme en 3.3, avec `GROQ_API_KEY` définie.
2. Modèle : la configuration publiée utilise `spring.ai.openai.chat.model=openai/gpt-oss-20b`. L'étape D.1 de l'énoncé recommande `openai/gpt-oss-120b` et cite `openai/gpt-oss-20b` comme modèle de remplacement lorsque le premier n'est pas disponible ; le quota quotidien gratuit de `gpt-oss-120b` (200 000 jetons par jour) étant épuisé le jour de l'exécution, la démonstration a été faite avec le second (analyse de la phrase de l'énoncé en [4.11](#411-d1--choix-du-modèle)). Pour utiliser `gpt-oss-120b`, changer cette seule ligne dans `assistant-service.properties` (commit dans le dépôt de configuration) et redémarrer `assistant-service` (le modèle est lu au démarrage).
3. Partir d'un état vide : redémarrer `historique-service` (historique en mémoire), attendre une trentaine de secondes (bail Eureka), puis redémarrer `assistant-service` (mémoire de conversation vide).
4. Ouvrir Swagger UI de la passerelle (`http://localhost:8888/swagger-ui/index.html`, définition `assistant-service`), dérouler `GET /chat`, « Try it out », saisir la question, laisser `conversation=tp7`, « Execute », dans l'ordre de la section 4.2. `http/scenarios.http` contient les mêmes requêtes pour le client HTTP d'IntelliJ.
5. Un LLM n'étant pas déterministe, la rédaction des réponses peut différer ; les appels d'outils et les traces attendus (colonne « Traces observées ») sont ceux à comparer. Les six tests de la garde de réponse (`mvn test -pl assistant-service`, classes `GardeReponseTest` et `ReponseNettoyeurTest`) n'appellent pas Groq.

## 4. Démonstration

Toutes les captures ont été prises sur la même installation : consoles et code dans IntelliJ IDEA 2026.3.0.1, pages web (Swagger UI, JSON du Config Server, tableau de bord Eureka) dans une fenêtre Edge privée, sans barre des tâches ni élément étranger. Les requêtes de D.8, D.3 et D.4 sont envoyées depuis **Swagger UI de la passerelle** (`http://localhost:8888/swagger-ui/index.html`, définition `assistant-service`, `GET /chat`, bouton « Try it out » puis « Execute ») : la zone « Responses » de chaque capture montre la requête `curl`, l'URL, le code HTTP et le corps de la réponse.

Modèle utilisé pour D.8, D.2 et D.4 : `openai/gpt-oss-20b` (commit de configuration `3d5fe44`), le quota quotidien gratuit de `gpt-oss-120b` étant épuisé. Un LLM n'étant pas déterministe, la rédaction exacte des réponses peut varier d'une exécution à l'autre ; les captures ci-dessous montrent une seule exécution, rejouée d'un trait.

Conditions de l'exécution D.8 : `historique-service` et `assistant-service` redémarrés juste avant (historique vide, mémoire de conversation vide), consoles de `calcul-service` effacées, configuration finale (agent branché sur la passerelle `http://localhost:8888`, serveurs MCP en `STATELESS`). Les questions 1 à 10 sont envoyées l'une après l'autre dans la conversation `tp7`, puis la question 9 dans la conversation `autre`.

### 4.1 Démarrage des sept programmes (D.7), Eureka et version de l'IDE

| Programme | Ligne « started » vérifiée | Capture |
|---|---|---|
| eureka-service | `Tomcat started on port 8761` | ![Eureka 8761](screenshots/start-eureka-8761.png) |
| config-service | `Tomcat started on port 9999` | ![Config 9999](screenshots/start-config-9999.png) |
| calcul-service (instance 1) | `Tomcat started on port 8081` | ![Calcul 8081](screenshots/start-calcul-8081.png) |
| calcul-service (instance 2) | `Tomcat started on port 8083` | ![Calcul 8083](screenshots/start-calcul-8083.png) |
| historique-service | `Tomcat started on port 8082` | ![Historique 8082](screenshots/start-historique-8082.png) |
| assistant-service | `Tomcat started on port 8090` | ![Assistant 8090](screenshots/start-assistant-8090.png) |
| gateway-service | `Netty started on port 8888` | ![Passerelle 8888](screenshots/start-gateway-8888.png) |

Tableau de bord Eureka : cinq applications, `ASSISTANT-SERVICE`, `CALCUL-SERVICE` (deux instances, 8083 et 8081), `CONFIG-SERVICE`, `GATEWAY-SERVICE` et `HISTORIQUE-SERVICE`.

![Tableau de bord Eureka](screenshots/eureka-dashboard.png)

Version de l'IDE :

![IntelliJ IDEA 2026.3.0.1](screenshots/ide-version-about.png)

### 4.2 D.8 — Premier dialogue avec l'agent

Requêtes : `GET /chat?question=...&conversation=tp7` depuis Swagger UI (« Try it out »). Pour chaque question : la requête, la réponse obtenue, les traces qui prouvent le chemin.

| N° | Question | Réponse obtenue | Traces observées |
|---|---|---|---|
| 1 | Bonjour, que sais-tu faire ? | `Je suis une calculatrice capable d'effectuer des opérations arithmétiques simples et de gérer un historique d'opérations.` | `assistant-service` seulement, aucun outil appelé |
| 2 | Combien font 8 plus 2 ? | `10` | `calcul-service:8081] MCP somme 8+2` |
| 3 | Multiplie 6 par 7 | `42` | `calcul-service:8083] MCP produit 6*7` |
| 4 | Divise 7 par 0 | `Erreur : division par 0 impossible.` | `calcul-service:8081] MCP division 7/0` ; ligne `ERROR … Error calling tool … Division par 0 impossible` de Spring AI, sans exception remontée à l'utilisateur |
| 5 | Enregistre dans l'historique la somme de 8 et 2 | `Operation n°1 enregistree : somme de 8 et 2 = 10.0.` | `historique-service] MCP enregistrerOperation somme 8 2`, `gRPC -> …:9091 : somme`, `calcul-service:8081] gRPC somme 8,2` |
| 6 | Enregistre aussi le produit de 6 par 7, puis la division de 7 par 2 | `Operation n°2 enregistree : produit de 6 et 7 = 42.0` et `Operation n°3 enregistree : division de 7 et 2 = 3.5` | exactement deux appels successifs, sans autre appel d'outil : `enregistrerOperation produit 6 7` (gRPC vers 9093, `calcul-service:8083] gRPC produit 6,7`) puis `enregistrerOperation division 7 2` (gRPC vers 9091, `calcul-service:8081] gRPC division 7,2`) |
| 7 | Enregistre la racine de 9 | `Erreur : opérateur inconnu « racine ».` | `historique-service] MCP enregistrerOperation racine 9 0` ; aucune trace dans `calcul-service` |
| 8 | Quelles opérations ai-je enregistrées ? | `n°1 : somme de 8 et 2 = 10.0`, `n°2 : produit de 6 et 7 = 42.0`, `n°3 : division de 7 et 2 = 3.5` | `historique-service] MCP listerOperations` |
| 9 | Et maintenant, multiplie le résultat de la première par 3 | `30` (la mémoire de la conversation fournit le 10) | `calcul-service:8081] MCP produit 10*3` ; aucun appel à `historique-service` pour la conversation `tp7` |
| 10 | Quelle est la capitale de la Tunisie ? | `JE NE SAIS PAS.` | aucun outil appelé |

**Preuve associée à chaque question (réponse Swagger UI + ligne de console).**

| N° | Réponse (zone « Responses ») | Ligne de trace correspondante |
|---|---|---|
| 1 | [d8-q01](screenshots/d8-q01.png) | [console de l'agent, début](screenshots/d8-console-assistant-debut.png) : question et réponse `(tp7)`, aucune ligne `MCP` ni `gRPC` dans les consoles de `calcul-service` et `historique-service` |
| 2 | [d8-q02](screenshots/d8-q02.png) | [calcul-service 8081](screenshots/d8-console-calcul-8081.png) : `MCP somme 8+2` |
| 3 | [d8-q03](screenshots/d8-q03.png) | [calcul-service 8083](screenshots/d8-console-calcul-8083.png) : `MCP produit 6*7` |
| 4 | [d8-q04](screenshots/d8-q04.png) | [calcul-service 8081](screenshots/d8-console-calcul-8081.png) : `MCP division 7/0` |
| 5 | [d8-q05](screenshots/d8-q05.png) | [historique-service](screenshots/d8-console-historique.png) : `MCP enregistrerOperation somme 8 2`, `gRPC -> …:9091 : somme` ; [calcul-service 8081](screenshots/d8-console-calcul-8081.png) : `gRPC somme 8,2` |
| 6 | [d8-q06](screenshots/d8-q06.png) | [historique-service](screenshots/d8-console-historique.png) : deux `enregistrerOperation` ; [8083](screenshots/d8-console-calcul-8083.png) : `gRPC produit 6,7` ; [8081](screenshots/d8-console-calcul-8081.png) : `gRPC division 7,2` |
| 7 | [d8-q07](screenshots/d8-q07.png) | [historique-service](screenshots/d8-console-historique.png) : `MCP enregistrerOperation racine 9 0` ; aucune ligne dans `calcul-service` |
| 8 | [d8-q08](screenshots/d8-q08.png) | [historique-service](screenshots/d8-console-historique.png) : `MCP listerOperations` |
| 9 | [d8-q09](screenshots/d8-q09.png) | [calcul-service 8081](screenshots/d8-console-calcul-8081.png) : `MCP produit 10*3` ; aucune ligne nouvelle dans `historique-service` |
| 10 | [d8-q10](screenshots/d8-q10.png) | [console de l'agent, fin](screenshots/d8-console-assistant-fin.png) : `(tp7) reponse : JE NE SAIS PAS`, sans ligne d'outil |

Question 6 : l'énoncé attend « opérations n° 2 (42) et n° 3 (3.5) enregistrées » ; la réponse confirme exactement ces deux opérations (et ne relit pas l'historique). Vérification : entre la question 5 et la question 7, la console d'`historique-service` contient exactement deux `enregistrerOperation` et aucun `listerOperations` ; `GET /operations` renvoie les trois opérations (n° 1, 2, 3) et aucune de plus. Question 8 : l'énoncé attend « liste des opérations 1, 2 et 3 » ; la réponse restitue ces trois opérations avec leurs opérateurs, opérandes et résultats, issues de `listerOperations`. Vérification de la question 7 : l'appel à `enregistrerOperation` avec l'opérateur `racine` est bien présent dans `historique-service` et l'erreur de l'outil est restituée à l'utilisateur.

Les alternances 8081 / 8083 viennent de la passerelle (MCP, mode `STATELESS`) et du tour de rôle de `CalculGrpcClient` (gRPC).

**Question 1.**

![D.8 question 1](screenshots/d8-q01.png)

**Question 2.**

![D.8 question 2](screenshots/d8-q02.png)

**Question 3.**

![D.8 question 3](screenshots/d8-q03.png)

**Question 4.**

![D.8 question 4](screenshots/d8-q04.png)

**Question 5.**

![D.8 question 5](screenshots/d8-q05.png)

**Question 6.**

![D.8 question 6](screenshots/d8-q06.png)

**Question 7.**

![D.8 question 7](screenshots/d8-q07.png)

**Question 8.**

![D.8 question 8](screenshots/d8-q08.png)

**Question 9.**

![D.8 question 9](screenshots/d8-q09.png)

**Question 10.**

![D.8 question 10](screenshots/d8-q10.png)

**Historique REST.** `GET /operations` (Swagger UI de la passerelle, définition `historique-service`) renvoie les trois opérations créées par l'agent : l'API REST et les outils MCP partagent le même `OperationService`.

![GET /operations](screenshots/d8-historique-operations.png)

**Consoles de la même exécution.**

Agent, début de la séquence :

![Console assistant-service, début](screenshots/d8-console-assistant-debut.png)

Agent, fin de la séquence (questions 6 à 10 et conversation `autre`) :

![Console assistant-service, fin](screenshots/d8-console-assistant-fin.png)

`historique-service` (`MCP enregistrerOperation …`, `gRPC -> … : opérateur`, `MCP listerOperations`) :

![Console historique-service](screenshots/d8-console-historique.png)

`calcul-service` instance 8081 puis 8083 :

![Console calcul-service 8081](screenshots/d8-console-calcul-8081.png)

![Console calcul-service 8083](screenshots/d8-console-calcul-8083.png)

### 4.3 D.2 — Six fois la question 2, six fois la question 5

**Adresses MCP en dur (configuration de l'étape D.4), version finale du code.** L'essai a été fait sur une copie temporaire du dépôt de configuration (un commit en plus, qui remet `connections.calcul.url=http://localhost:8081` et `connections.historique.url=http://localhost:8082`, sans `endpoint`). Le dépôt de livraison a été mis de côté, la copie servie par `config-service` (version `060bf46` visible dans la première capture), `config-service` et `assistant-service` redémarrés, consoles de `calcul-service` effacées, puis six questions 2 (`Combien font 8 plus 2 ?`) et six questions 5 (`Enregistre dans l'historique la somme de 8 et 2`) envoyées par « Try it out », une conversation distincte par question. Ensuite la copie a été supprimée, le dépôt de livraison (`3d5fe44`) remis en place (identique au contenu de `calculatrice-config-repo.zip`), `config-service` et `assistant-service` relancés, et la séquence D.8 de la section 4.2 rejouée sur cette configuration.

![D.2, configuration servie pendant l'essai](screenshots/d2-direct-config-essai.png)

Résultat : les six traces `MCP somme 8+2` sont toutes dans la console de l'instance 8081 ; l'instance 8083 n'en a aucune. Les six traces `gRPC somme 8,2` se partagent à égalité (trois sur 8081, trois sur 8083).

![D.2, calcul-service 8081, adresses en dur](screenshots/d2-direct-console-calcul-8081.png)

![D.2, calcul-service 8083, adresses en dur](screenshots/d2-direct-console-calcul-8083.png)

**Avec la passerelle (configuration finale).** Même série sur le code final (agent avec journal des outils), consoles effacées : trois traces `MCP somme 8+2` puis trois traces `gRPC somme 8,2` sur chaque instance.

![D.2, calcul-service 8081, passerelle](screenshots/d2-passerelle-console-calcul-8081.png)

![D.2, calcul-service 8083, passerelle](screenshots/d2-passerelle-console-calcul-8083.png)

### 4.4 D.3 — Question 9 avec `conversation=autre`

Requête : `GET /chat?question=Et maintenant, multiplie le résultat de la première par 3&conversation=autre`, envoyée après la séquence D.8 (historique contenant les opérations n° 1 à 3). Réponse obtenue sur le code final : **`24`**, soit 8 × 3 : sans la mémoire de `tp7`, le modèle n'a pas su retrouver « le résultat de la première » (10), a pris l'opérande 8 de l'opération n° 1 et l'a multiplié par 3. Traces : `MCP produit 8*3` dans la console de `calcul-service:8083` ([capture](screenshots/d8-console-calcul-8083.png)), `(autre) reponse : 24` dans la console de l'agent ([capture](screenshots/d8-console-assistant-fin.png)), aucun appel à `historique-service`. Lors d'un essai antérieur, le modèle avait au contraire relu l'opération avec `lireOperation 1` et répondu `30` : le comportement n'est pas déterministe. Les deux cas illustrent la réponse D.3 : l'agent ne dispose pas de la mémoire de `tp7`.

![D.3, conversation autre](screenshots/d3-conversation-autre.png)

### 4.5 D.4 — Prompt sans la phrase « tu ne calcules jamais toi-même… »

1. Phrase retirée de `CalculatriceAgent` (copie du fichier d'origine conservée) :

![D.4, prompt sans la phrase](screenshots/d4-prompt-sans-phrase.png)

2. Sur le code final (journal des outils inclus), `assistant-service` relancé, consoles de `calcul-service` effacées, puis question 2 (`Combien font 8 plus 2 ?`) envoyée par « Try it out » : réponse `10`.

![D.4, question 2 sans la phrase](screenshots/d4-q2-sans-phrase.png)

3. La trace est toujours présente : `calcul-service:8083] MCP somme 8+2` (la requête est tombée sur l'instance 8083 ; la console de 8081 est vide).

![D.4, console calcul-service 8081](screenshots/d4-console-calcul-8081.png)

![D.4, console calcul-service 8083](screenshots/d4-console-calcul-8083.png)

4. Phrase rétablie : le fichier est identique à la copie d'origine (même empreinte SHA-1), le prompt final est affiché ci-dessous et `assistant-service` a été relancé avec ce prompt.

![D.4, prompt rétabli](screenshots/d4-prompt-restaure.png)

### 4.6 E.1 — Traces DEBUG du client Spring AI

Après commit de `logging.level.org.springframework.ai=DEBUG` et `POST /actuator/refresh`, la question 2 produit quatre moments dans la console de l'agent : la requête envoyée à Groq (prompt système, question, historique), la demande d'appel d'outil `somme` avec les arguments `{"a":8,"b":2}`, le résultat de l'outil (`10`) renvoyé au modèle, puis la réponse finale (`10`).

![E.1, requête](screenshots/e1-debug-1-requete-prompt.png)

![E.1, demande d'appel d'outil](screenshots/e1-debug-2-demande-appel-outil.png)

![E.1, résultat de l'outil](screenshots/e1-debug-3-resultat-outil.png)

![E.1, réponse finale](screenshots/e1-debug-4-reponse-finale.png)

Retour au niveau INFO par un nouveau commit et un refresh : la réponse `["config.client.version","logging.level.org.springframework.ai"]` confirme que seule la propriété de journalisation a changé, sans redémarrage.

![E.1, refresh](screenshots/e1-refresh-info.png)

### 4.7 F.1 — Swagger UI de la passerelle

Swagger UI de la passerelle, définition `assistant-service`, serveur `http://localhost:8888/assistant-service` (route `RewritePath` qui retire le préfixe) :

![Swagger UI de la passerelle](screenshots/swagger-gateway-assistant.png)

Routes dynamiques de la passerelle (`GET http://localhost:8888/actuator/gateway/routes`) : une route par service, avec `RewritePath` :

![Routes de la passerelle](screenshots/f1-routes-gateway.png)

Appels via la passerelle :

- `GET http://localhost:8888/assistant-service/outils` : les sept outils (`division`, `produit`, `somme`, `soustraction`, `enregistrerOperation`, `lireOperation`, `listerOperations`).

![F.1, outils](screenshots/f1-1-outils.png)

- `GET http://localhost:8888/assistant-service/chat?question=Combien font 12 moins 5` : `7`.

![F.1, soustraction](screenshots/f1-2-soustraction.png)

- `GET http://localhost:8888/assistant-service/chat?question=Enregistre ce calcul dans l'historique` : `Operation n°4 enregistrée : soustraction de 12 et 5 = 7.0.`

![F.1, enregistrement](screenshots/f1-3-enregistrement.png)

- `GET http://localhost:8888/historique-service/operations/4` : l'opération n° 4 (soustraction, 12, 5, 7.0).

![F.1, opération 4](screenshots/f1-4-operation-4.png)

Consoles de cette séquence : `calcul-service:8083] MCP soustraction 12-5` (question 12 − 5) et `gRPC soustraction 12,5` (enregistrement), `historique-service] MCP enregistrerOperation soustraction 12 5` puis `gRPC -> …:9093 : soustraction`.

![F.1, console calcul-service 8081](screenshots/f1-console-calcul-8081.png)

![F.1, console calcul-service 8083](screenshots/f1-console-calcul-8083.png)

![F.1, console historique-service](screenshots/f1-console-historique.png)

### 4.8 F.2 — Serveurs MCP derrière la passerelle, mode STATELESS

Configuration (dépôt de configuration, commits F.2) : `connections.calcul.url=http://localhost:8888` avec `connections.calcul.endpoint=/calcul-service/mcp` (idem pour `historique`). Le client MCP ignore le chemin placé dans l'URL : le préfixe de la passerelle doit être donné dans `endpoint`. Les serveurs MCP sont passés en `spring.ai.mcp.server.protocol=STATELESS`.

Six fois la question 2 : trois traces `MCP somme 8+2` sur chaque instance, sans erreur.

![F.2, calcul-service 8081](screenshots/f2-console-calcul-8081.png)

![F.2, calcul-service 8083](screenshots/f2-console-calcul-8083.png)

Instance 8083 arrêtée (environ une minute d'attente, le temps que le bail Eureka expire et que la passerelle cesse de la proposer) : la question 2 reçoit sa réponse `10`, traitée par l'instance 8081 seule.

![F.2, question 2 avec 8083 arrêtée](screenshots/f2-q2-8083-arrete.png)

![F.2, 8083 arrêtée](screenshots/f2-arret-8083-console-calcul-8081.png)

Question 8 (`Quelles opérations ai-je enregistrées ?`) via Swagger UI de la passerelle, après la série D.2 : la réponse liste les quatre opérations enregistrées sur cette installation (n° 1 à 3 de D.8, n° 4 de F.1), obtenues par `listerOperations` à travers `POST :8888/historique-service/mcp`.

![F.2, question 8](screenshots/f2-question8-passerelle.png)

### 4.9 Dépôt de configuration

`http://localhost:9999/assistant-service/default` : deux sources de propriétés, `assistant-service.properties` et `application.properties` (les noms des sources affichent le chemin local du dépôt de configuration sur la machine de développement ; le nom d'utilisateur Windows y est le nom générique `USER`).

![Configuration d'assistant-service](screenshots/config-assistant-default.png)

`git log --oneline` du dépôt de configuration (commits B.3, C.3, D.4, E.1 et F.2, plus la question B.3 et le choix du modèle) :

```
3d5fe44 assistant-service : modele openai/gpt-oss-20b (quota de 200 000 jetons par jour de gpt-oss-120b de nouveau atteint)
6889b15 calcul-service : retour a calcul.max-operande=2000 (question B.3)
e55adda calcul-service : calcul.max-operande=5000 (question B.3)
ab32139 assistant-service : retour au modele recommande openai/gpt-oss-120b (D.1)
03672ed assistant-service : modele de repli openai/gpt-oss-20b (quota quotidien de gpt-oss-120b epuise)
692a887 assistant-service : endpoint MCP explicite derriere la passerelle (F.2)
0240868 Serveurs MCP en mode STATELESS pour le load balancing (F.2)
8ef3974 assistant-service : serveurs MCP joints via la passerelle (F.2)
14565cb Retour au niveau INFO pour les traces Spring AI (E.1)
ca33501 Traces DEBUG du client Spring AI (E.1)
3efc9ca assistant-service : retire include_reasoning de la config (positionne en code, booleen requis)
0061e29 assistant-service : include_reasoning=false (Groq refuse reasoning_content rejoue par Spring AI)
cb97798 Configuration d'assistant-service
3004445 Serveur MCP d'historique-service
5d2a582 Serveur MCP de calcul-service
370f0c8 Ajout de la configuration gRPC de calcul-service (calcul.max-operande=2000, metadonnee Eureka grpc.port)
09ba676 Configuration initiale de la calculatrice
```

![git log du dépôt de configuration](screenshots/config-repo-git-log.png)

### 4.10 Prérequis, B.3, B.4 et C.3

**Prérequis (page 2).** Valeurs par défaut vérifiées avant de commencer : `GET /calcul/config` renvoie `maxOperande: 2000` (profil `default`) et `GET /operations/config` renvoie `maxOperations: 50`.

![Prérequis, calcul-service](screenshots/pre-calcul-config.png)

![Prérequis, historique-service](screenshots/pre-historique-config.png)

**B.4 (page 12), démarrage de `calcul-service`.** Dans chaque console : `Located environment: name=calcul-service, profiles=[default]` (configuration du dépôt), `Registered tools: 4`, `Tomcat initialized with port 8081` (resp. 8083) ; les lignes `started on port` et le démarrage gRPC figurent en [4.1](#41-démarrage-des-sept-programmes-d7-eureka-et-version-de-lide). Swagger UI : `GET /calcul/somme` avec `a=2`, `b=3` répond `5`, sans `/mcp` dans la liste des opérations. `http://localhost:8081/mcp` ouvert dans le navigateur répond `HTTP ERROR 405` (un `GET` sans message JSON-RPC), comme l'énoncé l'annonce.

![B.4, GET /mcp dans le navigateur](screenshots/b4-get-mcp-navigateur.png)

![B.4, démarrage de calcul-service 8081](screenshots/b4-demarrage-calcul-8081-mcp.png)

![B.4, démarrage de calcul-service 8083](screenshots/b4-demarrage-calcul-8083-mcp.png)

![B.4, GET /calcul/somme a=2 b=3](screenshots/b4-calcul-somme-2-3.png)

**C.3 (page 15), démarrage de `historique-service`.** Tomcat sur 8082 et inscription Eureka ; l'API REST est inchangée (`POST /operations` avec `{"operateur":"somme","a":8,"b":2}` répond 201). L'identifiant est 4 parce que l'historique contenait déjà trois opérations à ce moment-là.

![C.3, démarrage de historique-service](screenshots/c3-demarrage-historique.png)

![C.3, POST /operations](screenshots/c3-historique-post-8-2.png)

**Question B.3 (page 12).** Le commit `calcul.max-operande=5000` suivi de `POST /actuator/refresh` sur 8081 seulement fait accepter 3000 + 1 par les trois points d'entrée de cette instance, sans redémarrage ; l'instance 8083 reste à 2000. Le même appel est fait avant (limite 2000 partout, refus par REST, gRPC `INVALID_ARGUMENT` et MCP `isError:true`), après (8081 : REST `3001`, gRPC `resultat=3001`, MCP `3001` ; 8083 : refus) et après retour à 2000 (commit puis refresh des deux instances).

![B.3, avant](screenshots/b3-avant.png)

![B.3, après](screenshots/b3-apres.png)

![B.3, retour à 2000](screenshots/b3-retour.png)

Au démarrage de l'agent (D.7), la console montre aussi les deux serveurs MCP joints (`calcul-mcp-server`, `historique-mcp-server`) :

![D.7, démarrage de assistant-service](screenshots/start-assistant-8090-mcp.png)

### 4.11 D.1 — Choix du modèle

Phrase de l'énoncé (page 16, étape D.1, point 4) : « vérifiez que `openai/gpt-oss-120b` est disponible […] Sinon, notez le nom d'un autre modèle cité dans la page *Tool Use* de la documentation Groq (par exemple `openai/gpt-oss-20b`, plus petit) : vous l'écrirez à l'étape D.4. »

Cette phrase autorise `openai/gpt-oss-20b` quand `gpt-oss-120b` n'est pas disponible dans la page *Models*. Elle ne traite pas expressément le cas d'un modèle disponible dont le quota quotidien gratuit est épuisé (200 000 jetons par jour pour `gpt-oss-120b`) ; l'erreur 429 citée page 25 ne vise que les quotas par minute et demande d'attendre une minute. Le choix de `gpt-oss-20b` pour la démonstration finale est donc une lecture extensive de l'énoncé, pas une application littérale. Le modèle recommandé reste configurable par une seule ligne (section 3.6) et la configuration est repassée sur `gpt-oss-120b` (commit `ab32139`) pour cette validation, puis revenue à `gpt-oss-20b` (commit `3d5fe44`) quand le quota a été de nouveau atteint. Une exécution complète de D.8 consomme environ 90 000 jetons : la validation intégrale de D.8 sur `gpt-oss-120b` avec le code final n'a pas pu être rejouée après le nouvel épuisement du quota.

### 4.12 Garde de présentation de l'agent et tests

Tests automatisés (`mvn test -pl assistant-service`, sans appel à Groq) : six tests, quatre pour `ReponseNettoyeur` (doublons, « JE NE SAIS PAS » parasite, raisonnement anglais, texte répété) et deux pour la garde de réponse (jamais de second enregistrement). Schémas : [D.1 question 5](schemas/d1-question5.svg) et [trajet de la question de synthèse 2](schemas/synthese-q2-trajet.svg).

![Schéma, trajet de la question 5](schemas/d1-question5.png)

![Schéma, trajet de la question de synthèse 2](schemas/synthese-q2-trajet.png)

## 5. Réponses aux questions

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

- **D.1.** Question 5 : Swagger UI → passerelle (Eureka : instances d'`ASSISTANT-SERVICE`) → `assistant-service` → HTTPS vers Groq (demande d'appel `enregistrerOperation`) → `tools/call` MCP (`POST :8082/mcp`) → `historique-service` → consultation d'Eureka (instances de `calcul-service`, métadonnée `grpc.port`) → gRPC vers `calcul-service` (trace dans la console) → `OperationService` → réponse remontant jusqu'à Groq, puis à Swagger UI. La question 6 nécessite au moins 3 requêtes vers Groq : une par appel d'outil (deux enregistrements successifs) plus une pour la réponse finale ; le modèle peut en ajouter (par exemple relire l'historique avant de répondre, ce que le prompt lui interdit désormais après un enregistrement).
- **D.2.** Avec la configuration D.4 (adresse MCP écrite en dur, `localhost:8081`), les traces MCP `somme` n'apparaissent que dans la console de l'instance 8081 : le client MCP ne consulte pas Eureka (captures « adresses en dur », section 4.3). Les traces gRPC (six questions 5) alternent entre 8081 et 8083 : `CalculGrpcClient` interroge Eureka et applique un tour de rôle (trois traces `gRPC somme 8,2` par instance, section 4.3, rejouées avec le code final). Le TP6 (D.4) montrait déjà cette alternance ; la différence tient à `assistant-service.properties` (adresses fixes) face à `CalculGrpcClient` (découverte dynamique). Une fois les connexions MCP passées par la passerelle (F.2), les traces MCP alternent à leur tour (trois par instance).
- **D.3.** Observé avec `conversation=autre` : l'agent répond **24** (8 × 3) sur la dernière exécution, au lieu de 30. La mémoire est indexée par `conversationId` et la conversation `autre` est vide : le modèle ne connaît pas « la première » ; il a pris l'opérande 8 de l'opération n° 1 au lieu de son résultat 10 (trace `MCP produit 8*3`, aucun appel à `historique-service`). Lors d'un essai précédent, il avait relu l'opération avec `lireOperation 1` puis répondu 30 : la bonne réponse n'est possible que si le modèle retrouve l'opération dans l'historique, et rien ne l'y oblige. Pour que la mémoire survive à un redémarrage d'`assistant-service`, il faut un `ChatMemoryRepository` persistant (JDBC par exemple) à la place de la mémoire vive ; pour qu'elle soit partagée entre conversations, il faudrait le même identifiant de conversation.
- **D.4.** Expérience réalisée (section 4.5) : sans la phrase, avec `gpt-oss-20b`, la question 2 donne toujours `10` **avec** la trace `MCP somme 8+2` dans `calcul-service`. Les outils sont donc toujours appelés ici : le reste du prompt (« tu dois obligatoirement utiliser les outils ») et les descriptions d'outils suffisent pour ce modèle sur un calcul aussi simple. Un seul essai ne prouve pas que le modèle n'y renoncera jamais : la phrase ne garantit pas l'appel (c'est le modèle qui décide) mais en réduit le risque, notamment pour des calculs triviaux, et c'est le prompt système qui impose le passage par les microservices. La phrase a été remise (prompt final vérifié).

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

## 6. Conformité à l'énoncé, exigence par exigence

Référence : le PDF de l'énoncé (29 pages). Statut « Conforme » : exigence contrôlée sur le code et sur les captures livrées ; « Conforme, avec observation » : exigence remplie, une précision à connaître.

| Exigence (page, consigne) | Attendu | Statut | Preuve |
|---|---|---|---|
| p. 2, Prérequis | `maxOperande: 2000`, `maxOperations: 50`, profil `default`, sauvegarde | Conforme | [calcul](screenshots/pre-calcul-config.png), [historique](screenshots/pre-historique-config.png) |
| p. 6, A.4 (cinq questions de conception) | Réponses rédigées | Conforme | [§5 partie A](#partie-a) |
| p. 7, B.1 | Dépendance Spring AI (serveur MCP) dans `calcul-service` | Conforme | `calcul-service/pom.xml`, [`Registered tools: 4`](screenshots/b4-demarrage-calcul-8081-mcp.png) |
| p. 8, B.2 | Classe `CalculTools`, 4 outils `@McpTool` | Conforme | `calcul-service/.../tools/CalculTools.java`, [liste des outils](screenshots/f1-1-outils.png) |
| p. 11, B.3 | `spring.ai.mcp.server.*` dans le dépôt de configuration, commit | Conforme | commit `5d2a582` ([git log](screenshots/config-repo-git-log.png)) |
| p. 12, B.4 | `Located environment`, outils enregistrés, Tomcat, Eureka, gRPC, Swagger `somme 2+3 = 5`, `/mcp` en 405 | Conforme | [8081](screenshots/b4-demarrage-calcul-8081-mcp.png), [8083](screenshots/b4-demarrage-calcul-8083-mcp.png), [somme](screenshots/b4-calcul-somme-2-3.png), [GET /mcp](screenshots/b4-get-mcp-navigateur.png), [gRPC et Tomcat](screenshots/start-calcul-8081.png) |
| p. 12, questions B.1 à B.3 | Réponses ; B.3 : 3000 + 1 accepté en REST, gRPC et MCP sur 8081 après refresh | Conforme | [§5 partie B](#partie-b), [avant](screenshots/b3-avant.png), [après](screenshots/b3-apres.png), [retour](screenshots/b3-retour.png) |
| p. 13, C.1 et C.2 | Dépendance, `HistoriqueTools` (3 outils) | Conforme | `historique-service/.../tools/HistoriqueTools.java`, [outils](screenshots/f1-1-outils.png) |
| p. 15, C.3 | Configuration MCP dans le dépôt, trois outils, REST inchangé (201) | Conforme | commit `3004445`, [démarrage](screenshots/c3-demarrage-historique.png), [POST /operations](screenshots/c3-historique-post-8-2.png) |
| p. 16, questions C.1 et C.2 | Réponses rédigées | Conforme | [§5 partie C](#partie-c) |
| p. 16, D.1 | Clé Groq hors dépôt ; modèle `gpt-oss-120b` ou, sinon, `gpt-oss-20b` | Conforme, avec observation | recherche du préfixe des clés Groq (`git grep`, énoncé p. 28) : aucun résultat ; le modèle livré est `gpt-oss-20b` (quota de `gpt-oss-120b` atteint) : [4.11](#411-d1--choix-du-modèle) |
| p. 16, D.2 | Module `assistant-service` (Spring AI, MCP client, Eureka, Config, springdoc) | Conforme | `assistant-service/pom.xml`, [Eureka](screenshots/eureka-dashboard.png) |
| p. 19, D.3 | Classe principale | Conforme | `AssistantServiceApplication.java` |
| p. 19, D.4 | `assistant-service.properties` dans le dépôt, deux sources | Conforme | commit `cb97798`, [page de configuration](screenshots/config-assistant-default.png) |
| p. 20, D.5 | `CalculatriceAgent` (prompt système, mémoire, outils MCP) | Conforme | [prompt](screenshots/d4-prompt-restaure.png), `CalculatriceAgent.java` |
| p. 22, D.6 | `AssistantController` : `GET /chat`, `GET /outils` | Conforme | [outils](screenshots/f1-1-outils.png), [Swagger](screenshots/swagger-gateway-assistant.png) |
| p. 23, D.7 | Sept programmes démarrés, clé en variable d'environnement | Conforme | [4.1](#41-démarrage-des-sept-programmes-d7-eureka-et-version-de-lide), [assistant et MCP](screenshots/start-assistant-8090-mcp.png) |
| p. 24, D.8 questions 1 à 10 | Réponse (Swagger UI) et trace (consoles) pour chaque question | Conforme, avec observation | [tableau de preuves](#42-d8--premier-dialogue-avec-lagent) ; réponses de LLM non déterministes, exécution sur `gpt-oss-20b` |
| p. 25, questions D.1, D.2, D.4 | Réponses et expériences | Conforme | [4.3](#43-d2--six-fois-la-question-2-six-fois-la-question-5), [4.5](#45-d4--prompt-sans-la-phrase--tu-ne-calcules-jamais-toi-même-), [§5 partie D](#partie-d) |
| p. 25, question D.3 | `conversation=autre`, réponse et explication | Conforme, avec observation | [4.4](#44-d3--question-9-avec-conversationautre) : `24` observé, `30` lors d'un essai antérieur |
| p. 25, E.1 | Traces DEBUG : requête, demande d'outil, résultat, réponse ; retour à INFO | Conforme | [4.6](#46-e1--traces-debug-du-client-spring-ai) |
| p. 25-26, questions E.1 et E.2 | Réponses | Conforme | [§5 partie E](#partie-e) |
| p. 26, F.1 | Swagger UI de la passerelle, routes dynamiques, appels via la passerelle | Conforme | [4.7](#47-f1--swagger-ui-de-la-passerelle) |
| p. 26, F.2 | MCP via la passerelle, mode `STATELESS`, alternance 8081 / 8083, arrêt d'une instance | Conforme | [4.8](#48-f2--serveurs-mcp-derrière-la-passerelle-mode-stateless) |
| p. 27, questions F.1 à F.3 | Réponses | Conforme | [§5 partie F](#partie-f) |
| p. 27-28, questions de synthèse 1 à 11 | Réponses ; schéma du trajet (question 2) | Conforme | [§5 synthèse](#questions-de-synthèse), [schéma](schemas/synthese-q2-trajet.png) |
| p. 28, livrables | Projet à six modules, archive du dépôt de configuration avec `.git`, aucune clé | Conforme | `calculatrice-config-repo.zip` (commits du TP, dernier `3d5fe44`), recherche du préfixe des clés Groq (`git grep`) : aucun résultat |
| p. 28-29, captures demandées | `/outils` (7 outils), console DEBUG, Eureka (5 services), page de configuration + `git log`, consoles F.2, sept consoles `started` | Conforme | [outils](screenshots/f1-1-outils.png), [DEBUG](screenshots/e1-debug-2-demande-appel-outil.png), [Eureka](screenshots/eureka-dashboard.png), [configuration](screenshots/config-assistant-default.png), [git log](screenshots/config-repo-git-log.png), [F.2](screenshots/f2-console-calcul-8081.png), [4.1](#41-démarrage-des-sept-programmes-d7-eureka-et-version-de-lide) |
