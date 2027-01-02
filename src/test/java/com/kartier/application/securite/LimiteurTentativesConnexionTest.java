package com.kartier.application.securite;

import com.kartier.domain.exception.TropDeTentativesException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Limitation des tentatives de connexion (#35) : au plus N échecs par clé dans une fenêtre glissante.
 * Les clés sont opaques : l'appelant y met l'IP ou le compte, le limiteur ne connaît ni l'une ni l'autre.
 * L'horloge est injectée pour éprouver l'expiration sans attendre réellement.
 */
class LimiteurTentativesConnexionTest {

    private static final int MAX = 5;
    private static final Duration FENETRE = Duration.ofMinutes(15);
    private static final String IP = "ip:203.0.113.7";
    private static final String COMPTE = "compte:a@exemple.test";

    /** Horloge que le test fait avancer à la demande. */
    private static final class HorlogeReglable extends Clock {
        private Instant maintenant = Instant.parse("2027-01-02T10:00:00Z");

        void avancerDe(Duration duree) {
            maintenant = maintenant.plus(duree);
        }

        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return maintenant; }
    }

    private final HorlogeReglable horloge = new HorlogeReglable();
    private final LimiteurTentativesConnexion limiteur =
        new LimiteurTentativesConnexion(MAX, FENETRE, horloge, 1_000);

    @Nested
    @DisplayName("seuil")
    class Seuil {

        @Test
        @DisplayName("laisse passer tant que le nombre d'échecs reste sous le seuil")
        void sousLeSeuil() {
            for (int i = 0; i < MAX - 1; i++) {
                assertThatCode(() -> limiteur.verifier(IP)).doesNotThrowAnyException();
                limiteur.echec(IP);
            }
            assertThatCode(() -> limiteur.verifier(IP)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("refuse la tentative suivante une fois le seuil atteint")
        void auSeuil() {
            for (int i = 0; i < MAX; i++) {
                limiteur.echec(IP);
            }
            assertThatThrownBy(() -> limiteur.verifier(IP))
                .isInstanceOf(TropDeTentativesException.class);
        }

        @Test
        @DisplayName("le refus annonce le délai restant avant un nouvel essai")
        void annonceLeDelai() {
            for (int i = 0; i < MAX; i++) {
                limiteur.echec(IP);
            }
            horloge.avancerDe(Duration.ofMinutes(5));
            assertThatThrownBy(() -> limiteur.verifier(IP))
                .isInstanceOfSatisfying(TropDeTentativesException.class,
                    trop -> assertThat(trop.getAttente()).isEqualTo(Duration.ofMinutes(10)));
        }

        @Test
        @DisplayName("aucun message ne contient la clé, donc ni IP ni compte")
        void aucuneFuiteDeCle() {
            for (int i = 0; i < MAX; i++) {
                limiteur.echec(COMPTE);
            }
            assertThatThrownBy(() -> limiteur.verifier(COMPTE))
                .hasMessageNotContaining("exemple.test");
        }
    }

    @Nested
    @DisplayName("fenêtre glissante")
    class Fenetre {

        @Test
        @DisplayName("la fenêtre écoulée libère la clé")
        void fenetreEcoulee() {
            for (int i = 0; i < MAX; i++) {
                limiteur.echec(IP);
            }
            horloge.avancerDe(FENETRE.plusSeconds(1));
            assertThatCode(() -> limiteur.verifier(IP)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("un échec après l'expiration ne ressuscite pas les échecs déjà expirés")
        void echecsExpiresOublies() {
            for (int i = 0; i < MAX - 1; i++) {
                limiteur.echec(IP);
            }
            horloge.avancerDe(FENETRE.plusSeconds(1));
            limiteur.echec(IP);
            assertThatCode(() -> limiteur.verifier(IP)).doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("isolation et remise à zéro")
    class IsolationEtRemiseAZero {

        @Test
        @DisplayName("deux clés sont comptées séparément : bloquer une IP ne bloque pas un compte")
        void clesIndependantes() {
            for (int i = 0; i < MAX; i++) {
                limiteur.echec(IP);
            }
            assertThatThrownBy(() -> limiteur.verifier(IP)).isInstanceOf(TropDeTentativesException.class);
            assertThatCode(() -> limiteur.verifier(COMPTE)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("une connexion réussie remet le compteur de la clé à zéro")
        void succesRemetAZero() {
            for (int i = 0; i < MAX - 1; i++) {
                limiteur.echec(IP);
            }
            limiteur.succes(IP);
            for (int i = 0; i < MAX - 1; i++) {
                limiteur.echec(IP);
            }
            assertThatCode(() -> limiteur.verifier(IP)).doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("bornes de mémoire et concurrence")
    class BornesEtConcurrence {

        @Test
        @DisplayName("le nombre de clés retenues ne dépasse pas la capacité : pas de fuite par IP inventée")
        void capaciteBornee() {
            LimiteurTentativesConnexion borne = new LimiteurTentativesConnexion(MAX, FENETRE, horloge, 10);
            for (int i = 0; i < 500; i++) {
                borne.echec("ip:198.51.100." + i);
            }
            assertThat(borne.clesRetenues()).isLessThanOrEqualTo(10);
        }

        /**
         * Le dépassement sous rafale est une propriété assumée, pas un défaut masqué : entre {@code verifier} et
         * {@code echec} se place la vérification réelle des identifiants (lecture en base puis BCrypt), qu'on ne
         * peut pas tenir sous verrou. Quelques requêtes déjà en vol franchissent donc le contrôle avant que la
         * première n'enregistre son échec. Le dépassement est borné par le nombre de requêtes simultanées et
         * n'augmente pas avec la durée de l'attaque : un attaquant y gagne une poignée d'essais par fenêtre, pas
         * des milliers. Ce que le limiteur garantit strictement, et que ce test exige : la clé finit bloquée, et
         * le dépassement ne dépasse pas le nombre de fils.
         */
        @Test
        @DisplayName("sous accès concurrent, le dépassement reste borné par les requêtes en vol et la clé finit bloquée")
        void concurrence() throws InterruptedException {
            int fils = 8;
            ExecutorService pool = Executors.newFixedThreadPool(fils);
            CountDownLatch depart = new CountDownLatch(1);
            CountDownLatch fini = new CountDownLatch(fils);
            AtomicInteger acceptees = new AtomicInteger();
            try {
                for (int i = 0; i < fils; i++) {
                    pool.execute(() -> {
                        try {
                            depart.await();
                            for (int j = 0; j < 10; j++) {
                                try {
                                    limiteur.verifier(IP);
                                    acceptees.incrementAndGet();
                                    limiteur.echec(IP);
                                } catch (TropDeTentativesException attendu) {
                                    // la clé est bloquée : c'est le comportement recherché
                                }
                            }
                        } catch (InterruptedException interrompu) {
                            Thread.currentThread().interrupt();
                        } finally {
                            fini.countDown();
                        }
                    });
                }
                depart.countDown();
                assertThat(fini.await(10, TimeUnit.SECONDS)).isTrue();
            } finally {
                pool.shutdownNow();
            }
            // 80 tentatives ont été lancées ; seules quelques-unes, déjà en vol au moment du franchissement,
            // ont pu passer au-delà du seuil. Le dépassement est donc borné par le nombre de fils.
            assertThat(acceptees.get())
                .as("tentatives acceptées : au plus le seuil plus les requêtes déjà en vol")
                .isGreaterThanOrEqualTo(MAX)
                .isLessThanOrEqualTo(MAX + fils - 1);
            // L'invariant strict : la clé est bloquée à la fin, quelle que soit l'ordonnance des fils.
            assertThatThrownBy(() -> limiteur.verifier(IP))
                .as("la clé doit finir bloquée")
                .isInstanceOf(TropDeTentativesException.class);
        }
    }
}
