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

| Étape | Commit | Contenu |
|---|---|---|
| B.3 | Serveur MCP de calcul-service | `spring.ai.mcp.server.*` dans `calcul-service.properties` |
| C.3 | Serveur MCP d'historique-service | `spring.ai.mcp.server.*` dans `historique-service.properties` |
| D.4 | Configuration d'assistant-service | nouveau `assistant-service.properties` : base-url Groq, modèle, température, connexions MCP |
| E.1 | Traces DEBUG du client Spring AI, puis retour au niveau INFO | `logging.level.org.springframework.ai` (appliqué par `POST /actuator/refresh`) |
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

## 4. Démonstration

Toutes les captures ont été prises dans IntelliJ IDEA 2026.3.0.1 (sauf la page Swagger et le tableau de bord Eureka, ouverts dans une fenêtre Edge privée parce qu'IntelliJ n'a pas de navigateur intégré). Les requêtes de l'énoncé sont envoyées avec le client HTTP d'IntelliJ (`http/scenarios.http`), qui remplace les « Try it out » de Swagger UI : les URL, les paramètres et les réponses sont les mêmes. Les captures montrent les résultats tels qu'ils sont apparus, sans retouche ; un LLM n'étant pas déterministe, les écarts observés sont indiqués à chaque scénario.

Déroulement : les réponses des questions 1 à 7 ont été capturées lors d'un premier passage, puis le service d'historique et l'agent ont été redémarrés et la séquence a été rejouée d'un trait pour obtenir des consoles cohérentes avec les questions 8 à 10. Les consoles de la section 4.2 sont celles de ce second passage. Configuration finale : agent branché sur la passerelle (`http://localhost:8888`), serveurs MCP en mode `STATELESS`.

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

Requêtes : `GET http://localhost:8090/chat?question=...&conversation=tp7`. Pour chaque question : la requête, la réponse obtenue, les traces qui prouvent le chemin.

| N° | Question | Réponse obtenue | Traces observées |
|---|---|---|---|
| 1 | Bonjour, que sais-tu faire ? | Présentation : opérations arithmétiques et gestion de l'historique | `assistant-service` seulement, aucun outil appelé |
| 2 | Combien font 8 plus 2 ? | `10` | `calcul-service:8083] MCP somme 8+2` |
| 3 | Multiplie 6 par 7 | `42` | `calcul-service:8081] MCP produit 6*7` |
| 4 | Divise 7 par 0 | Erreur expliquée : division par 0 impossible | `calcul-service:8083] MCP division 7/0` ; ligne `ERROR … Error calling tool` journalisée par Spring AI, sans exception remontée à l'utilisateur |
| 5 | Enregistre dans l'historique la somme de 8 et 2 | `Operation n°1 enregistrée : somme de 8 et 2 = 10.0.` | `historique-service] MCP enregistrerOperation somme 8 2`, `gRPC -> …:9091 : somme`, `calcul-service:8081] gRPC somme 8,2` |
| 6 | Enregistre aussi le produit de 6 par 7, puis la division de 7 par 2 | Opérations n° 2 (42.0) et n° 3 (3.5) enregistrées (texte répété deux fois) | deux appels d'outil successifs : `enregistrerOperation produit 6 7` (gRPC vers 9093, `calcul-service:8083] gRPC produit 6,7`) puis `enregistrerOperation division 7 2` (gRPC vers 9091, `calcul-service:8081] gRPC division 7,2`) |
| 7 | Enregistre la racine de 9 | Échec expliqué : opérateur « racine » inconnu | `historique-service] MCP enregistrerOperation racine 9 0` ; aucune trace dans `calcul-service` |
| 8 | Quelles opérations ai-je enregistrées ? | Liste des opérations n° 1, 2 et 3 | `historique-service] MCP listerOperations` |
| 9 | Et maintenant, multiplie le résultat de la première par 3 | `30` (la mémoire de la conversation fournit le 10) | `calcul-service:8081] MCP produit 10*3` ; aucun appel à `historique-service` |
| 10 | Quelle est la capitale de la Tunisie ? | `JE NE SAIS PAS` | aucun outil appelé |

Les alternances 8081 / 8083 de ce tableau (MCP `somme` sur 8083, `produit` sur 8081, `division` sur 8083 ; gRPC `somme` sur 8081, `produit` sur 8083, `division` sur 8081) viennent de la passerelle (MCP, mode `STATELESS`) et du tour de rôle de `CalculGrpcClient` (gRPC).

**Question 1.** Réponse : « Je suis l'assistant de la calculatrice : je réalise des opérations arithmétiques (somme, soustraction, produit, division) et je gère leur historique. »

![D.8 question 1](screenshots/d8-q01.png)

**Question 2.** Réponse : `10`.

![D.8 question 2](screenshots/d8-q02.png)

**Question 3.** Réponse : `42`.

![D.8 question 3](screenshots/d8-q03.png)

**Question 4.** Réponse du premier passage : « Erreur : division par 0 impossible. Vous ne pouvez pas diviser un nombre par zéro. »

![D.8 question 4](screenshots/d8-q04.png)

Écarts observés sur cette question (le texte de l'outil est toujours « Division par 0 impossible », c'est la rédaction finale du modèle qui varie) :

- au second passage, la réponse est « Erreur : Division par 0 impossible. Vous ne pouvez pas diviser un nombre par zéro.Je ne sais pas.JE NE SAIS PAS » (voir la console de l'agent plus bas) : le modèle ajoute la consigne « JE NE SAIS PAS » à la suite de son explication ;
- lors d'un essai, le raisonnement interne du modèle a fuité dans la réponse (texte en anglais « Oops, we already responded… ») ;
- lors d'un autre essai : « L'opération a échoué : on ne peut pas diviser par 0.JE NE SAIS PAS ».

![Essai 1 : fuite du raisonnement](screenshots/d8-q04-essai1.png)

![Essai 2 : JE NE SAIS PAS ajouté](screenshots/d8-q04-essai2.png)

**Question 5.** Réponse : `Operation n°1 enregistrée : somme de 8 et 2 = 10.0.`

![D.8 question 5](screenshots/d8-q05.png)

**Question 6.** Deux outils appelés dans la même réponse. Le modèle écrit un texte avant et après les appels : la liste des opérations n° 2 et n° 3 apparaît deux fois dans la réponse.

![D.8 question 6](screenshots/d8-q06.png)

**Question 7.** Réponse : « Erreur : opérateur inconnu « racine ». Seuls les opérateurs somme, soustraction, produit et division sont acceptés. » La trace `MCP enregistrerOperation racine 9 0` est présente dans `historique-service` et rien n'apparaît dans `calcul-service` : l'erreur est produite par l'outil, comme attendu.

Écart constaté puis corrigé : dans une première version, le modèle refusait de lui-même l'opérateur « racine » sans appeler l'outil (aucune trace côté `historique-service`), parce que la description de `enregistrerOperation` ne disait pas que l'outil devait être appelé pour un opérateur inconnu. La description précise désormais les opérateurs acceptés et demande d'appeler l'outil quand même pour tout autre opérateur (`HistoriqueTools.java`) ; après ce correctif, la séquence complète a été rejouée et les autres réponses sont restées conformes à l'attendu, aux variations de rédaction près signalées pour les questions 4 et 6. Au second passage, la formulation de l'erreur est plus longue (voir la console de l'agent) mais l'appel à l'outil est bien présent.

![D.8 question 7](screenshots/d8-q07.png)

**Question 8.**

![D.8 question 8](screenshots/d8-q08.png)

**Question 9.** `30`, sans appel à `historique-service` : la mémoire de la conversation `tp7` contient la liste produite à la question 8.

![D.8 question 9](screenshots/d8-q09.png)

**Question 10.** Réponse : `JE NE SAIS PAS`, sans outil.

![D.8 question 10](screenshots/d8-q10.png)

**Historique REST.** `GET http://localhost:8082/operations` renvoie les trois opérations créées par l'agent : l'API REST et les outils MCP partagent le même `OperationService`.

![GET /operations](screenshots/d8-historique-operations.png)

**Consoles du second passage.**

Agent (questions 1 à 5) puis (questions 6 à 10 et conversation `autre`) :

![Console assistant-service, début](screenshots/d8-console-assistant-debut.png)

![Console assistant-service, fin](screenshots/d8-console-assistant.png)

`historique-service` (`MCP enregistrerOperation …`, `gRPC -> … : opérateur`, `MCP listerOperations`, `MCP lireOperation 1`) :

![Console historique-service](screenshots/d8-console-historique.png)

`calcul-service` instance 8081 puis 8083 :

![Console calcul-service 8081](screenshots/d8-console-calcul-8081.png)

![Console calcul-service 8083](screenshots/d8-console-calcul-8083.png)

### 4.3 D.2 — Six fois la question 2

Avec les adresses MCP écrites en dur (`localhost:8081`, configuration D.4), toutes les traces MCP `somme` arrivent dans la console de l'instance 8081 (sept lignes `MCP somme 8+2`, six requêtes de l'expérience plus une de la séquence précédente) ; l'instance 8083 n'en reçoit aucune. Ces deux captures ont été prises avec la configuration d'avant la passerelle.

![D.2, calcul-service 8081](screenshots/d2-console-calcul-8081.png)

![D.2, calcul-service 8083](screenshots/d2-console-calcul-8083.png)

L'alternance des traces gRPC (`CalculGrpcClient`) se lit dans les consoles de la section 4.2 : `somme` sur 8081, `produit` sur 8083, `division` sur 8081. La répétition six fois de la question 5 n'a pas été rejouée à part.

### 4.4 D.3 — Question 9 avec `conversation=autre`

Requête : `GET http://localhost:8090/chat?question=Et maintenant, multiplie le résultat de la première par 3&conversation=autre`. Réponse obtenue : `30`. Trace : `MCP lireOperation 1` dans `historique-service` (console de la section 4.2, dernière ligne), puis `MCP produit 10*3` dans `calcul-service:8081`, et la ligne `(autre) reponse : 30` dans la console de l'agent. La mémoire de `tp7` n'est pas utilisée : le modèle est allé chercher l'opération n° 1 dans l'historique (voir la réponse D.3).

![D.3, conversation autre](screenshots/d3-conversation-autre.png)

### 4.5 E.1 — Traces DEBUG du client Spring AI

Après commit de `logging.level.org.springframework.ai=DEBUG` et `POST /actuator/refresh`, la question 2 produit quatre moments dans la console de l'agent : la requête envoyée à Groq (prompt système, question, historique), la demande d'appel d'outil `somme` avec les arguments `{"a":8,"b":2}`, le résultat de l'outil (`10`) renvoyé au modèle, puis la réponse finale (`10`).

![E.1, requête](screenshots/e1-debug-1-requete-prompt.png)

![E.1, demande d'appel d'outil](screenshots/e1-debug-2-demande-appel-outil.png)

![E.1, résultat de l'outil](screenshots/e1-debug-3-resultat-outil.png)

![E.1, réponse finale](screenshots/e1-debug-4-reponse-finale.png)

Retour au niveau INFO par un nouveau commit et un refresh : la réponse `["config.client.version","logging.level.org.springframework.ai"]` confirme que seule la propriété de journalisation a changé, sans redémarrage.

![E.1, refresh](screenshots/e1-refresh-info.png)

### 4.6 F.1 — Swagger UI de la passerelle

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

### 4.7 F.2 — Serveurs MCP derrière la passerelle, mode STATELESS

Configuration (dépôt de configuration, commits F.2) : `connections.calcul.url=http://localhost:8888` avec `connections.calcul.endpoint=/calcul-service/mcp` (idem pour `historique`). Le client MCP ignore le chemin placé dans l'URL : le préfixe de la passerelle doit être donné dans `endpoint`. Les serveurs MCP sont passés en `spring.ai.mcp.server.protocol=STATELESS`.

Six fois la question 2 : trois traces `MCP somme 8+2` sur chaque instance, sans erreur.

![F.2, calcul-service 8081](screenshots/f2-console-calcul-8081.png)

![F.2, calcul-service 8083](screenshots/f2-console-calcul-8083.png)

Instance 8083 arrêtée : les questions continuent de recevoir une réponse, traitées par l'instance 8081 seule.

![F.2, 8083 arrêtée](screenshots/f2-arret-8083-console-calcul-8081.png)

Question 8 via la passerelle (`POST :8888/historique-service/mcp` pour `listerOperations`). Réponse : la liste « n° 1 : somme de 8 et 2 = 10.0 », répétée deux fois (texte écrit avant et après l'appel d'outil).

![F.2, question 8](screenshots/f2-question8-passerelle.png)

### 4.8 Dépôt de configuration

`http://localhost:9999/assistant-service/default` : deux sources de propriétés, `assistant-service.properties` et `application.properties`.

![Configuration d'assistant-service](screenshots/config-assistant-default.png)

`git log --oneline` du dépôt de configuration (commits B.3, C.3, D.4, E.1 et F.2) :

```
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

- **D.1.** Question 5 : Swagger UI → passerelle (Eureka : instances d'`ASSISTANT-SERVICE`) → `assistant-service` → HTTPS vers Groq (demande d'appel `enregistrerOperation`) → `tools/call` MCP (`POST :8082/mcp`) → `historique-service` → consultation d'Eureka (instances de `calcul-service`, métadonnée `grpc.port`) → gRPC vers `calcul-service` (trace dans la console) → `OperationService` → réponse remontant jusqu'à Groq, puis à Swagger UI. La question 6 nécessite 3 allers-retours vers Groq : un par appel d'outil (deux enregistrements successifs, le modèle ne demandant qu'un outil à la fois) plus un pour la réponse finale, soit 3 requêtes (2 demandes d'outil + 1 réponse).
- **D.2.** Les traces MCP `somme` n'apparaissent que dans la console de l'instance 8081 : l'URL du serveur MCP est écrite en dur (`localhost:8081`) et le client MCP ne consulte pas Eureka. Les traces gRPC alternent entre 8081 et 8083 : `CalculGrpcClient` interroge Eureka et applique un tour de rôle. Le TP6 (D.4) montrait déjà cette alternance ; la différence tient à `assistant-service.properties` (adresses fixes) face à `CalculGrpcClient` (découverte dynamique).
- **D.3.** Observé avec `conversation=autre` : l'agent répond quand même **30**, mais pas grâce à une mémoire partagée. Sa mémoire est indexée par `conversationId` et la conversation `autre` est vide ; le modèle a donc cherché « la première » dans l'historique avec l'outil `lireOperation` (trace `MCP lireOperation 1` dans la console d'`historique-service`, puis `MCP produit 10*3` dans `calcul-service`). La réponse n'est correcte ici que parce que l'historique contenait déjà l'opération n° 1 (8 + 2) ; sans opération enregistrée, l'agent n'aurait aucun moyen de retrouver ce « 10 ». Pour que la mémoire survive à un redémarrage d'`assistant-service`, il faut un `ChatMemoryRepository` persistant (JDBC par exemple) à la place de la mémoire vive.
- **D.4.** Sans la phrase « tu ne calcules jamais toi-même », le modèle peut répondre directement « 10 » sans appeler l'outil : aucune trace dans `calcul-service`. C'est le prompt système qui impose le passage par les microservices. (Cette expérience n'a pas été rejouée dans la démonstration : la réponse repose sur la lecture du prompt et du comportement observé en D.8.)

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
