package com.kartier.application.securite;

import com.kartier.domain.exception.TropDeTentativesException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Compte les échecs de connexion par clé opaque et refuse au-delà d'un seuil (#35), pour freiner la force brute
 * et le bourrage d'identifiants. L'appelant décide de ce qu'est une clé — l'adresse IP ou le compte visé — et le
 * limiteur n'en connaît jamais le sens : ses messages n'en contiennent rien.
 *
 * <p>Fenêtre glissante grossière, volontairement : chaque clé retient l'instant de son premier échec encore
 * valable et un compteur. Quand la fenêtre est écoulée, le compteur repart de zéro. C'est plus grossier qu'une
 * liste d'horodatages, mais borné en mémoire et suffisant pour ralentir une attaque ; une connexion réussie
 * efface la clé.
 *
 * <p><strong>Dépassement sous rafale, assumé.</strong> {@code verifier} et {@code echec} sont deux sections
 * critiques distinctes, parce que la vérification réelle des identifiants (lecture en base puis BCrypt) se place
 * entre les deux et ne peut pas être tenue sous verrou. Quelques requêtes déjà en vol franchissent donc le
 * contrôle avant que la première n'enregistre son échec : le nombre d'essais qui atteignent la vérification peut
 * dépasser le seuil, d'au plus le nombre de requêtes simultanées. Ce dépassement ne croît pas avec la durée de
 * l'attaque — il coûte une poignée d'essais par fenêtre, pas des milliers. Ce qui est strictement garanti : le
 * nombre d'échecs ENREGISTRÉS ne dépasse jamais le seuil dans la fenêtre, et la clé finit bloquée. Une garantie
 * stricte sur les essais exigerait de réserver la place dès le contrôle, donc de libérer cette réservation même
 * en cas de panne au milieu d'une requête : plus fragile que le gain.
 *
 * <p>La mémoire est bornée par {@code capaciteMaximale} : sans cela, un attaquant qui change d'adresse à chaque
 * tentative ferait grossir la table indéfiniment. Les entrées expirées partent en premier, puis la plus
 * anciennement utilisée. Un état en mémoire par instance suffit tant que l'application tourne en exemplaire
 * unique ; à plusieurs instances, il faudra un compteur partagé (Redis), dette à déclarer le jour venu.
 */
@Component
public class LimiteurTentativesConnexion {

    private final int maxTentatives;
    private final Duration fenetre;
    private final Clock horloge;
    private final int capaciteMaximale;

    /** Accès toujours sous {@code synchronized(compteurs)} : les tentatives arrivent en parallèle. */
    private final LinkedHashMap<String, Compteur> compteurs;

    private static final class Compteur {
        private Instant debut;
        private int echecs;

        Compteur(Instant debut) {
            this.debut = debut;
            this.echecs = 0;
        }
    }

    public LimiteurTentativesConnexion(
        @Value("${kartier.securite.connexion.max-tentatives:5}") int maxTentatives,
        @Value("${kartier.securite.connexion.fenetre:PT15M}") Duration fenetre,
        Clock horloge,
        @Value("${kartier.securite.connexion.capacite:50000}") int capaciteMaximale) {
        if (maxTentatives < 1) {
            throw new IllegalArgumentException("max-tentatives doit valoir au moins 1");
        }
        if (capaciteMaximale < 1) {
            throw new IllegalArgumentException("capacite doit valoir au moins 1");
        }
        this.maxTentatives = maxTentatives;
        this.fenetre = Objects.requireNonNull(fenetre, "fenetre");
        this.horloge = Objects.requireNonNull(horloge, "horloge");
        this.capaciteMaximale = capaciteMaximale;
        // accessOrder = true : l'itérateur commence par l'entrée la moins récemment utilisée.
        this.compteurs = new LinkedHashMap<>(16, 0.75f, true);
    }

    /**
     * Refuse la tentative si la clé a déjà atteint le seuil dans la fenêtre en cours.
     *
     * @throws TropDeTentativesException avec le temps restant avant un nouvel essai
     */
    public void verifier(String cle) {
        Objects.requireNonNull(cle, "cle");
        Instant maintenant = horloge.instant();
        synchronized (compteurs) {
            Compteur compteur = compteurs.get(cle);
            if (compteur == null || expire(compteur, maintenant)) {
                return;
            }
            if (compteur.echecs >= maxTentatives) {
                Duration restant = fenetre.minus(Duration.between(compteur.debut, maintenant));
                throw new TropDeTentativesException(maxTentatives, restant.isNegative() ? Duration.ZERO : restant);
            }
        }
    }

    /** Enregistre un échec pour cette clé. */
    public void echec(String cle) {
        Objects.requireNonNull(cle, "cle");
        Instant maintenant = horloge.instant();
        synchronized (compteurs) {
            Compteur compteur = compteurs.get(cle);
            if (compteur == null || expire(compteur, maintenant)) {
                compteur = new Compteur(maintenant);
                compteurs.put(cle, compteur);
            }
            compteur.echecs++;
            faireDeLaPlace(maintenant);
        }
    }

    /** Oublie les échecs de cette clé : la connexion a réussi. */
    public void succes(String cle) {
        Objects.requireNonNull(cle, "cle");
        synchronized (compteurs) {
            compteurs.remove(cle);
        }
    }

    /** Nombre de clés actuellement retenues, pour les tests et la supervision. */
    public int clesRetenues() {
        synchronized (compteurs) {
            return compteurs.size();
        }
    }

    private boolean expire(Compteur compteur, Instant maintenant) {
        return Duration.between(compteur.debut, maintenant).compareTo(fenetre) >= 0;
    }

    /** Évince d'abord les fenêtres écoulées, puis, si besoin, les clés les moins récemment utilisées. */
    private void faireDeLaPlace(Instant maintenant) {
        if (compteurs.size() <= capaciteMaximale) {
            return;
        }
        Iterator<Map.Entry<String, Compteur>> parcours = compteurs.entrySet().iterator();
        while (parcours.hasNext() && compteurs.size() > capaciteMaximale) {
            if (expire(parcours.next().getValue(), maintenant)) {
                parcours.remove();
            }
        }
        Iterator<Map.Entry<String, Compteur>> anciennes = compteurs.entrySet().iterator();
        while (anciennes.hasNext() && compteurs.size() > capaciteMaximale) {
            anciennes.next();
            anciennes.remove();
        }
    }
}
