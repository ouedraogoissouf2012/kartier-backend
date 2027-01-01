package com.kartier.web.controller;

import com.kartier.application.port.in.ComputeMatchingScoreUseCase;
import com.kartier.application.port.in.CreateServiceUseCase;
import com.kartier.bootstrap.config.SecurityConfig;
import com.kartier.domain.exception.AccesServiceRefuseException;
import com.kartier.domain.exception.CoordonneesInvalidesException;
import com.kartier.domain.exception.RayonRechercheInvalideException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.ServiceOffert;
import com.kartier.domain.model.matching.CriteresMatching;
import com.kartier.domain.model.matching.RayonRecherche;
import com.kartier.domain.model.matching.ServiceClasse;
import com.kartier.domain.model.trustscore.ResultatMetrique;
import com.kartier.domain.model.trustscore.StatutTrustScore;
import com.kartier.domain.model.trustscore.TrustScore;
import com.kartier.infrastructure.security.AuthentificationParJeton;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static com.kartier.domain.model.trustscore.MetriqueTrustScore.COMPLETION;
import static com.kartier.domain.model.trustscore.MetriqueTrustScore.LITIGES;
import static com.kartier.domain.model.trustscore.MetriqueTrustScore.NOTE;
import static com.kartier.domain.model.trustscore.MetriqueTrustScore.TEMPS_REPONSE;
import static com.kartier.domain.model.trustscore.MetriqueTrustScore.VERIFICATION;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contrat HTTP de {@code GET /api/v1/services/search} (#13), avec la vraie configuration de sécurité : les champs
 * d'avant #13 sont tous conservés, le score et son détail s'y ajoutent, l'ordre est celui du use case. La recherche est
 * ouverte à tout compte authentifié ; la publication ({@code POST}) est réservée au rôle PRESTATAIRE du jeton, revérifié
 * en base par le use case (#24).
 */
@WebMvcTest(controllers = ServiceController.class)
@Import(SecurityConfig.class)
class ServiceControllerTest {

    private static final String CLIENT = "cccccccc-0000-0000-0000-000000000001";
    private static final UUID PRESTATAIRE = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final UUID NOUVEAU = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000002");
    private static final UUID SERVICE = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID SERVICE_NOUVEAU = UUID.fromString("10000000-0000-0000-0000-000000000002");

    @Autowired
    private MockMvc mvc;

    @MockBean
    private ComputeMatchingScoreUseCase computeMatchingScoreUseCase;

    @MockBean
    private CreateServiceUseCase createServiceUseCase;

    @MockBean
    private AuthentificationParJeton authentificationParJeton;

    @Test
    @WithMockUser(username = CLIENT)
    @DisplayName("résultats dans l'ordre du use case : champs d'avant #13 intacts, score et détail par métrique en plus")
    void rechercheClassee() throws Exception {
        when(computeMatchingScoreUseCase.execute(any())).thenReturn(List.of(
            ServiceClasse.noter(service(SERVICE, PRESTATAIRE, 1.25), new CriteresMatching(1.25, new RayonRecherche(5.0), calcule(85), 1, 2)),
            ServiceClasse.noter(service(SERVICE_NOUVEAU, NOUVEAU, 0.5), new CriteresMatching(0.5, new RayonRecherche(5.0), nonCalcule(), 0, 0))));

        mvc.perform(get("/api/v1/services/search")
                .param("lat", "5.35").param("lon", "-3.98").param("rayon", "5").param("categorie", "PLOMBERIE"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(2)))
            // Champs d'avant #13
            .andExpect(jsonPath("$[0].id").value(SERVICE.toString()))
            .andExpect(jsonPath("$[0].prestataireId").value(PRESTATAIRE.toString()))
            .andExpect(jsonPath("$[0].prestataireNom").value("Yao Plomberie"))
            .andExpect(jsonPath("$[0].prestatairePhotoUrl").value("https://cdn.example.test/yao.jpg"))
            .andExpect(jsonPath("$[0].prestataireLatitude").value(5.36))
            .andExpect(jsonPath("$[0].prestataireLongitude").value(-3.99))
            .andExpect(jsonPath("$[0].categorie").value("PLOMBERIE"))
            .andExpect(jsonPath("$[0].titre").value("Réparation de fuite"))
            .andExpect(jsonPath("$[0].description").value("Intervention sous 24 h"))
            .andExpect(jsonPath("$[0].tarif").value(15000))
            .andExpect(jsonPath("$[0].disponible").value(true))
            .andExpect(jsonPath("$[0].distanceKm").value(1.25))
            .andExpect(jsonPath("$[0].prestataireVerifie").value(true))
            // Score : 35 × 3/4 + 25 × 0,85 + 20 × 1/2 + 20 × 2/3 = 26,25 + 21,25 + 10 + 13,33 = 70,8
            .andExpect(jsonPath("$[0].scoreMatching").value(70.8))
            .andExpect(jsonPath("$[0].detailMatching.rayonKm").value(5.0))
            .andExpect(jsonPath("$[0].detailMatching.trustScore").value(85))
            .andExpect(jsonPath("$[0].detailMatching.demandesEnCours").value(1))
            .andExpect(jsonPath("$[0].detailMatching.collaborations").value(2))
            .andExpect(jsonPath("$[0].detailMatching.metriques", hasSize(4)))
            .andExpect(jsonPath("$[0].detailMatching.metriques[0].code").value("DISTANCE"))
            .andExpect(jsonPath("$[0].detailMatching.metriques[0].poids").value(35))
            .andExpect(jsonPath("$[0].detailMatching.metriques[0].valeur").value(75.0))
            .andExpect(jsonPath("$[0].detailMatching.metriques[0].statut").value("MESUREE"))
            .andExpect(jsonPath("$[0].detailMatching.metriques[1].code").value("TRUST_SCORE"))
            .andExpect(jsonPath("$[0].detailMatching.metriques[1].poids").value(25))
            .andExpect(jsonPath("$[0].detailMatching.metriques[1].valeur").value(85.0))
            .andExpect(jsonPath("$[0].detailMatching.metriques[2].code").value("DISPONIBILITE"))
            .andExpect(jsonPath("$[0].detailMatching.metriques[2].poids").value(20))
            .andExpect(jsonPath("$[0].detailMatching.metriques[2].valeur").value(50.0))
            .andExpect(jsonPath("$[0].detailMatching.metriques[3].code").value("HISTORIQUE"))
            .andExpect(jsonPath("$[0].detailMatching.metriques[3].poids").value(20))
            .andExpect(jsonPath("$[0].detailMatching.metriques[3].valeur").value(66.7))
            // Nouveau prestataire : trust non calculé, valeur neutre
            .andExpect(jsonPath("$[1].id").value(SERVICE_NOUVEAU.toString()))
            .andExpect(jsonPath("$[1].scoreMatching").value(64.0))
            .andExpect(jsonPath("$[1].detailMatching.trustScore").value(nullValue()))
            .andExpect(jsonPath("$[1].detailMatching.metriques[1].valeur").value(50.0))
            .andExpect(jsonPath("$[1].detailMatching.metriques[1].statut").value("NEUTRE"));

        verify(computeMatchingScoreUseCase).execute(new ComputeMatchingScoreUseCase.Query(
            UUID.fromString(CLIENT), 5.35, -3.98, 5.0, CategorieService.PLOMBERIE));
    }

    @Test
    @WithMockUser(username = CLIENT)
    @DisplayName("sans rayon ni catégorie : 5 km, toutes catégories ; l'historique est celui de l'utilisateur authentifié")
    void valeursParDefaut() throws Exception {
        when(computeMatchingScoreUseCase.execute(any())).thenReturn(List.of());

        mvc.perform(get("/api/v1/services/search").param("lat", "5.35").param("lon", "-3.98"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(0)));

        verify(computeMatchingScoreUseCase).execute(new ComputeMatchingScoreUseCase.Query(
            UUID.fromString(CLIENT), 5.35, -3.98, 5.0, null));
    }

    @Test
    @WithMockUser(username = CLIENT)
    @DisplayName("coordonnées invalides : 400 avec le message du domaine")
    void coordonneesInvalides() throws Exception {
        when(computeMatchingScoreUseCase.execute(any()))
            .thenThrow(new CoordonneesInvalidesException("Latitude invalide : un nombre compris entre -90 et 90 est attendu"));

        mvc.perform(get("/api/v1/services/search").param("lat", "91").param("lon", "-3.98"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.message").value("Latitude invalide : un nombre compris entre -90 et 90 est attendu"));
    }

    @Test
    @WithMockUser(username = CLIENT)
    @DisplayName("rayon non fini : 400 avec le message du domaine, sans renvoyer la valeur reçue")
    void rayonInvalide() throws Exception {
        when(computeMatchingScoreUseCase.execute(any())).thenThrow(new RayonRechercheInvalideException(
            "Rayon de recherche invalide : un nombre de kilomètres supérieur à 0 et d'au plus 50 est attendu"));

        mvc.perform(get("/api/v1/services/search").param("lat", "5.35").param("lon", "-3.98").param("rayon", "NaN"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.message")
                .value("Rayon de recherche invalide : un nombre de kilomètres supérieur à 0 et d'au plus 50 est attendu"));
    }

    @ParameterizedTest(name = "lat={0}, lon={1}, rayon={2}")
    @CsvSource({"90, 180, 50", "-90, -180, 0.001", "-0.0, -0.0, 4.9E-324", "5.35, -3.98, 49.999999"})
    @WithMockUser(username = CLIENT)
    @DisplayName("coordonnées et rayon aux bornes (pôles, antiméridien, 50 km, plus petit rayon positif) : 200 (#33)")
    void entreesAuxBornes(String lat, String lon, String rayon) throws Exception {
        rechercheAppliqueLeDomaine();

        mvc.perform(get("/api/v1/services/search").param("lat", lat).param("lon", lon).param("rayon", rayon))
            .andExpect(status().isOk());

        verify(computeMatchingScoreUseCase).execute(new ComputeMatchingScoreUseCase.Query(
            UUID.fromString(CLIENT), Double.parseDouble(lat), Double.parseDouble(lon), Double.parseDouble(rayon), null));
    }

    @ParameterizedTest(name = "lat={0}, lon={1}")
    @CsvSource(delimiter = ';', value = {
        // Juste au-delà, très loin, non finies : « 1e400 » se lit +∞, « NaN » et « Infinity » sont acceptés par Double.
        "90.000001; 0; Latitude invalide : un nombre compris entre -90 et 90 est attendu",
        "-90.000001; 0; Latitude invalide : un nombre compris entre -90 et 90 est attendu",
        "1e400; 0; Latitude invalide : un nombre compris entre -90 et 90 est attendu",
        "NaN; 0; Latitude invalide : un nombre compris entre -90 et 90 est attendu",
        "-Infinity; 0; Latitude invalide : un nombre compris entre -90 et 90 est attendu",
        "0; 180.000001; Longitude invalide : un nombre compris entre -180 et 180 est attendu",
        "0; -180.000001; Longitude invalide : un nombre compris entre -180 et 180 est attendu",
        "0; Infinity; Longitude invalide : un nombre compris entre -180 et 180 est attendu",
        "0; NaN; Longitude invalide : un nombre compris entre -180 et 180 est attendu",
    })
    @WithMockUser(username = CLIENT)
    @DisplayName("coordonnée hors bornes ou non finie : 400 COORDONNEES_INVALIDES, message du domaine (#33)")
    void coordonneesRefusees(String lat, String lon, String message) throws Exception {
        rechercheAppliqueLeDomaine();

        mvc.perform(get("/api/v1/services/search").param("lat", lat).param("lon", lon))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.code").value("COORDONNEES_INVALIDES"))
            .andExpect(jsonPath("$.message").value(message));
    }

    @ParameterizedTest(name = "rayon={0}")
    @ValueSource(strings = {"0", "-0", "-1", "50.000001", "51", "20015", "1e400", "NaN", "Infinity", "-Infinity"})
    @WithMockUser(username = CLIENT)
    @DisplayName("rayon nul, négatif, au-delà de 50 km ou non fini : 400 RAYON_RECHERCHE_INVALIDE, message du domaine (#33)")
    void rayonRefuse(String rayon) throws Exception {
        rechercheAppliqueLeDomaine();

        mvc.perform(get("/api/v1/services/search").param("lat", "5.35").param("lon", "-3.98").param("rayon", rayon))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.code").value("RAYON_RECHERCHE_INVALIDE"))
            .andExpect(jsonPath("$.message")
                .value("Rayon de recherche invalide : un nombre de kilomètres supérieur à 0 et d'au plus 50 est attendu"));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
        "lon=-3.98; PARAMETRE_MANQUANT; Paramètre « lat » manquant",
        "lat=5.35; PARAMETRE_MANQUANT; Paramètre « lon » manquant",
        "lat=cinq&lon=-3.98; PARAMETRE_INVALIDE; Valeur invalide pour « lat »",
        "lat=5.35&lon=-3.98&rayon=dix; PARAMETRE_INVALIDE; Valeur invalide pour « rayon »",
    })
    @WithMockUser(username = CLIENT)
    @DisplayName("coordonnée absente ou qui n'est pas un nombre : 400 avec son code, le use case n'est pas appelé (#33)")
    void parametreAbsentOuIllisible(String requete, String code, String message) throws Exception {
        mvc.perform(get("/api/v1/services/search?" + requete))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value(code))
            .andExpect(jsonPath("$.message").value(message));

        verifyNoInteractions(computeMatchingScoreUseCase);
    }

    @Test
    @WithMockUser(username = CLIENT)
    @DisplayName("rayon présent mais vide : le rayon par défaut, 5 km (#33)")
    void rayonVide() throws Exception {
        rechercheAppliqueLeDomaine();

        mvc.perform(get("/api/v1/services/search").param("lat", "5.35").param("lon", "-3.98").param("rayon", ""))
            .andExpect(status().isOk());

        verify(computeMatchingScoreUseCase).execute(new ComputeMatchingScoreUseCase.Query(
            UUID.fromString(CLIENT), 5.35, -3.98, RayonRecherche.PAR_DEFAUT_KM, null));
    }

    /** Le use case simulé contrôle la saisie comme le vrai, par les objets du domaine : la saisie HTTP les atteint telle quelle. */
    private void rechercheAppliqueLeDomaine() {
        when(computeMatchingScoreUseCase.execute(any())).thenAnswer(appel -> {
            ComputeMatchingScoreUseCase.Query recherche = appel.getArgument(0);
            new com.kartier.domain.vo.GeoLocation(recherche.latitude(), recherche.longitude());
            new RayonRecherche(recherche.rayonKm());
            return List.of();
        });
    }

    @Test
    @WithMockUser(username = CLIENT)
    @DisplayName("latitude absente ou catégorie inconnue : 400, le use case n'est pas appelé")
    void parametresInvalides() throws Exception {
        mvc.perform(get("/api/v1/services/search").param("lon", "-3.98"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("Paramètre « lat » manquant"));
        mvc.perform(get("/api/v1/services/search").param("lat", "5.35").param("lon", "-3.98").param("categorie", "SORCELLERIE"))
            .andExpect(status().isBadRequest());

        verifyNoInteractions(computeMatchingScoreUseCase);
    }

    @Test
    @DisplayName("sans authentification : refusé, le use case n'est jamais appelé")
    void nonAuthentifie() throws Exception {
        mvc.perform(get("/api/v1/services/search").param("lat", "5.35").param("lon", "-3.98"))
            .andExpect(status().isForbidden());

        verifyNoInteractions(computeMatchingScoreUseCase);
    }

    @Nested
    @DisplayName("POST /api/v1/services (#24)")
    class Publication {

        private static final String CORPS = """
            {"categorie": "PLOMBERIE", "titre": "Réparation de fuite", "description": "Intervention sous 24 h", "tarif": 15000}
            """;

        @Test
        @DisplayName("jeton PRESTATAIRE : 201, le prestataire est celui du jeton, jamais une valeur du corps")
        void prestataire() throws Exception {
            when(createServiceUseCase.execute(any())).thenReturn(service(SERVICE, PRESTATAIRE, 0.0));

            String corpsAvecUnAutrePrestataire = """
                {"prestataireId": "%s", "categorie": "PLOMBERIE", "titre": "Réparation de fuite",
                 "description": "Intervention sous 24 h", "tarif": 15000}
                """.formatted(NOUVEAU);

            publier(user(PRESTATAIRE.toString()).roles("PRESTATAIRE"), corpsAvecUnAutrePrestataire)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(SERVICE.toString()))
                .andExpect(jsonPath("$.prestataireId").value(PRESTATAIRE.toString()));

            verify(createServiceUseCase).execute(new CreateServiceUseCase.Command(PRESTATAIRE, CategorieService.PLOMBERIE,
                "Réparation de fuite", "Intervention sous 24 h", new BigDecimal("15000")));
        }

        @ParameterizedTest(name = "jeton {0}")
        @ValueSource(strings = {"CLIENT", "ADMIN"})
        @DisplayName("jeton CLIENT ou ADMIN : 403, le use case n'est jamais appelé")
        void autreRole(String role) throws Exception {
            publier(user(CLIENT).roles(role), CORPS)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("Accès refusé"));

            verifyNoInteractions(createServiceUseCase);
        }

        @Test
        @DisplayName("refus du use case (compte désactivé en base malgré le jeton) : 403 avec son message")
        void refusDuUseCase() throws Exception {
            when(createServiceUseCase.execute(any())).thenThrow(AccesServiceRefuseException.compteDesactive());

            publier(user(PRESTATAIRE.toString()).roles("PRESTATAIRE"), CORPS)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("Compte désactivé"));
        }

        @Test
        @DisplayName("sans authentification : refusé, le use case n'est jamais appelé")
        void nonAuthentifie() throws Exception {
            mvc.perform(post("/api/v1/services").contentType(MediaType.APPLICATION_JSON).content(CORPS))
                .andExpect(status().isForbidden());

            verifyNoInteractions(createServiceUseCase);
        }

        @ParameterizedTest(name = "tarif {0}")
        @CsvSource(nullValues = "absent", value = {"1, 1", "10000000, 10000000", "15000.0, 15000.0", "1.5E4, 1.5E4",
            "null, absent", "absent, absent"})
        @DisplayName("tarif entier de 1 à 10 000 000 FCFA (bornes comprises), nul ou absent : 201, transmis au use case (#33)")
        void tarifAccepte(String tarif, String transmis) throws Exception {
            when(createServiceUseCase.execute(any())).thenReturn(service(SERVICE, PRESTATAIRE, 0.0));

            publier(user(PRESTATAIRE.toString()).roles("PRESTATAIRE"), corpsAvecTarif(tarif))
                .andExpect(status().isCreated());

            verify(createServiceUseCase).execute(new CreateServiceUseCase.Command(PRESTATAIRE, CategorieService.PLOMBERIE,
                "Réparation de fuite", null, transmis == null ? null : new BigDecimal(transmis)));
        }

        @ParameterizedTest(name = "tarif {0}")
        @CsvSource(delimiter = ';', value = {
            "0; Le tarif doit être d'au moins 1 FCFA (sans tarif : prix à discuter)",
            "-1; Le tarif doit être d'au moins 1 FCFA (sans tarif : prix à discuter)",
            "10000001; Le tarif ne doit pas dépasser 10000000 FCFA",
            "1e400; Le tarif ne doit pas dépasser 10000000 FCFA",
            "15000.5; Le tarif doit être un nombre entier de francs CFA, sans décimale",
            "9999999.99; Le tarif doit être un nombre entier de francs CFA, sans décimale",
        }, quoteCharacter = '"')
        @DisplayName("tarif nul, négatif, décimal ou au-delà de 10 000 000 FCFA : 400 VALIDATION_ECHOUEE, use case non appelé (#33)")
        void tarifRefuse(String tarif, String message) throws Exception {
            publier(user(PRESTATAIRE.toString()).roles("PRESTATAIRE"), corpsAvecTarif(tarif))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("VALIDATION_ECHOUEE"))
                .andExpect(jsonPath("$.message").value(message));

            verifyNoInteractions(createServiceUseCase);
        }

        @Test
        @DisplayName("tarif décimal sous le minimum (0,5) : les deux règles violées sont nommées (#33)")
        void tarifDecimalSousLeMinimum() throws Exception {
            publier(user(PRESTATAIRE.toString()).roles("PRESTATAIRE"), corpsAvecTarif("0.5"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ECHOUEE"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.allOf(
                    org.hamcrest.Matchers.containsString("Le tarif doit être d'au moins 1 FCFA"),
                    org.hamcrest.Matchers.containsString("Le tarif doit être un nombre entier de francs CFA, sans décimale"))));

            verifyNoInteractions(createServiceUseCase);
        }

        @ParameterizedTest(name = "tarif {0}")
        @ValueSource(strings = {"\"NaN\"", "\"Infinity\"", "\"quinze mille\"", "true"})
        @DisplayName("tarif qui n'est pas un nombre (NaN, Infinity, texte) : 400 VALIDATION_ECHOUEE nommant le champ (#33)")
        void tarifIllisible(String tarif) throws Exception {
            publier(user(PRESTATAIRE.toString()).roles("PRESTATAIRE"), corpsAvecTarif(tarif))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ECHOUEE"))
                .andExpect(jsonPath("$.message").value("Valeur invalide pour « tarif »"));

            verifyNoInteractions(createServiceUseCase);
        }

        @Test
        @DisplayName("refus du tarif par le domaine (défense en profondeur) : 400 TARIF_INVALIDE avec son message (#33)")
        void refusDuDomaine() throws Exception {
            when(createServiceUseCase.execute(any())).thenAnswer(appel -> {
                CreateServiceUseCase.Command commande = appel.getArgument(0);
                com.kartier.domain.vo.Tarif.facultatif(commande.tarif().negate());
                return service(SERVICE, PRESTATAIRE, 0.0);
            });

            publier(user(PRESTATAIRE.toString()).roles("PRESTATAIRE"), corpsAvecTarif("15000"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TARIF_INVALIDE"))
                .andExpect(jsonPath("$.message").value(
                    "Tarif invalide : un nombre entier de francs CFA est attendu, de 1 FCFA à 10 000 000 FCFA (sans tarif : prix à discuter)"));
        }

        @Test
        @DisplayName("réponse : le tarif est un nombre entier de francs CFA, sans décimales (#33)")
        void tarifEnFrancsEntiers() throws Exception {
            when(createServiceUseCase.execute(any())).thenReturn(service(SERVICE, PRESTATAIRE, 0.0));

            publier(user(PRESTATAIRE.toString()).roles("PRESTATAIRE"), CORPS)
                .andExpect(status().isCreated())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"tarif\":15000,")));
        }

        /** Corps valide hors tarif ; un tarif {@code null} est absent du corps, les autres y sont écrits tels quels. */
        private static String corpsAvecTarif(String tarif) {
            return "{\"categorie\": \"PLOMBERIE\", \"titre\": \"Réparation de fuite\""
                + (tarif == null ? "" : ", \"tarif\": " + tarif) + "}";
        }

        private ResultActions publier(RequestPostProcessor utilisateur, String corps) throws Exception {
            return mvc.perform(post("/api/v1/services").with(utilisateur)
                .contentType(MediaType.APPLICATION_JSON)
                .content(corps));
        }
    }

    private static ServiceOffert service(UUID id, UUID prestataire, double distanceKm) {
        return ServiceOffert.builder()
            .id(id)
            .prestataireId(prestataire)
            .prestataireNom("Yao Plomberie")
            .prestatairePhotoUrl("https://cdn.example.test/yao.jpg")
            .prestataireLatitude(5.36)
            .prestataireLongitude(-3.99)
            .categorie(CategorieService.PLOMBERIE)
            .titre("Réparation de fuite")
            .description("Intervention sous 24 h")
            .tarif(new com.kartier.domain.vo.Tarif(15_000))
            .disponible(true)
            .distanceKm(distanceKm)
            .prestataireVerifie(true)
            .build();
    }

    private static TrustScore calcule(int score) {
        return new TrustScore(StatutTrustScore.CALCULE, score, List.of(
            ResultatMetrique.disponible(NOTE, BigDecimal.valueOf(score), 3),
            ResultatMetrique.insuffisant(COMPLETION, 0),
            ResultatMetrique.indisponible(TEMPS_REPONSE),
            ResultatMetrique.disponible(VERIFICATION, new BigDecimal("100.0"), 1),
            ResultatMetrique.indisponible(LITIGES)));
    }

    private static TrustScore nonCalcule() {
        return new TrustScore(StatutTrustScore.NON_CALCULE, null, List.of(
            ResultatMetrique.insuffisant(NOTE, 0),
            ResultatMetrique.insuffisant(COMPLETION, 0),
            ResultatMetrique.indisponible(TEMPS_REPONSE),
            ResultatMetrique.disponible(VERIFICATION, new BigDecimal("100.0"), 1),
            ResultatMetrique.indisponible(LITIGES)));
    }
}
