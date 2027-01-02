package com.kartier.application.fake;

import com.kartier.application.port.out.CanalNotificationPort.Envoye;
import com.kartier.application.port.out.CanalNotificationPort.ResultatEnvoi;
import com.kartier.application.port.out.LoadEscaladeNotificationPort;
import com.kartier.application.port.out.TracerEnvoiNotificationPort;
import com.kartier.domain.model.notification.CanalNotification;
import com.kartier.domain.model.notification.EscaladeNotification;
import com.kartier.domain.model.notification.EtatEscalade;
import com.kartier.domain.model.notification.MessageANotifier;
import com.kartier.domain.model.notification.PreferencesNotification;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Implémentation en mémoire des ports de la cascade des notifications (substitut LSP de
 * {@code EscaladeNotificationPersistenceAdapter}). Elle reproduit le contrat de l'adapter réel, vérifié sur
 * PostgreSQL par {@code EscaladeNotificationPersistenceAdapterIT} :
 * <ul>
 *   <li>{@link #reserver} ne réussit qu'une fois par couple (notification, canal) — c'est l'unicité que la base tient ;</li>
 *   <li>{@link #aEscalader} rend les non lues de la fenêtre d'escalade dont tous les canaux n'ont pas été tentés, la
 *       plus ancienne d'abord, bornées au lot demandé ;</li>
 *   <li>{@link #etat} joint les préférences du destinataire, celles par défaut s'il n'a rien réglé.</li>
 * </ul>
 */
public class InMemoryEscaladeNotifications implements LoadEscaladeNotificationPort, TracerEnvoiNotificationPort {

    /** Une notification de la boîte, telle que la cascade la voit. */
    public record Entree(UUID id, UUID destinataireId, String titre, String message, LocalDateTime creeeLe,
                         LocalDateTime lueLe) {
    }

    /** Une tentative tracée. */
    public record Tentative(UUID notificationId, CanalNotification canal, LocalDateTime tenteLe, String issue,
                            String detail) {
    }

    private final Map<UUID, Entree> notifications = new LinkedHashMap<>();
    private final Map<UUID, Set<CanalNotification>> reserves = new LinkedHashMap<>();
    private final List<Tentative> tentatives = new ArrayList<>();
    private final InMemoryPreferencesNotification preferences;

    public InMemoryEscaladeNotifications(InMemoryPreferencesNotification preferences) {
        this.preferences = preferences;
    }

    @Override
    public List<UUID> aEscalader(LocalDateTime maintenant, int limite) {
        LocalDateTime depuis = maintenant.minus(CanalNotification.FENETRE_D_ESCALADE);
        return notifications.values().stream()
            .filter(entree -> entree.lueLe() == null)
            .filter(entree -> !entree.creeeLe().isAfter(maintenant) && !entree.creeeLe().isBefore(depuis))
            .filter(entree -> canauxReserves(entree.id()).size() < CanalNotification.escalades().size())
            .sorted(Comparator.comparing(Entree::creeeLe).thenComparing(Entree::id))
            .limit(limite)
            .map(Entree::id)
            .toList();
    }

    @Override
    public Optional<EtatEscalade> etat(UUID notificationId) {
        return Optional.ofNullable(notifications.get(notificationId)).map(entree -> new EtatEscalade(
            entree.id(), entree.destinataireId(), entree.creeeLe(), entree.lueLe(), canauxReserves(entree.id()),
            preferences.findByUtilisateurId(entree.destinataireId())
                .orElseGet(() -> PreferencesNotification.parDefaut(entree.destinataireId()))));
    }

    @Override
    public Optional<MessageANotifier> message(UUID notificationId) {
        return Optional.ofNullable(notifications.get(notificationId))
            .map(entree -> new MessageANotifier(entree.id(), entree.destinataireId(), entree.titre(), entree.message()));
    }

    @Override
    public boolean reserver(UUID notificationId, CanalNotification canal, LocalDateTime le) {
        Set<CanalNotification> deja = reserves.computeIfAbsent(notificationId,
            id -> EnumSet.noneOf(CanalNotification.class));
        if (!deja.add(canal)) {
            return false;
        }
        tentatives.add(new Tentative(notificationId, canal, le, null, null));
        return true;
    }

    @Override
    public void noterIssue(UUID notificationId, CanalNotification canal, ResultatEnvoi resultat) {
        for (int i = 0; i < tentatives.size(); i++) {
            Tentative tentative = tentatives.get(i);
            if (tentative.notificationId().equals(notificationId) && tentative.canal() == canal) {
                boolean envoye = resultat instanceof Envoye;
                tentatives.set(i, new Tentative(notificationId, canal, tentative.tenteLe(),
                    envoye ? "ENVOYE" : "INDISPONIBLE", detail(resultat)));
                return;
            }
        }
        throw new IllegalStateException("Issue notée sans réservation : " + notificationId + " / " + canal);
    }

    private static String detail(ResultatEnvoi resultat) {
        return resultat instanceof Envoye envoye ? envoye.reference()
            : ((com.kartier.application.port.out.CanalNotificationPort.Indisponible) resultat).raison();
    }

    /** Ajoute une notification dans la boîte (arrange des tests). */
    public void existe(Entree entree) {
        notifications.put(entree.id(), entree);
    }

    /** Marque cette notification ouverte à l'instant donné. */
    public void ouverte(UUID notificationId, LocalDateTime le) {
        Entree entree = notifications.get(notificationId);
        notifications.put(notificationId, new Entree(entree.id(), entree.destinataireId(), entree.titre(),
            entree.message(), entree.creeeLe(), le));
    }

    /** Réserve un canal sans passer par le use case, pour simuler une tentative déjà faite. */
    public void dejaTente(UUID notificationId, CanalNotification canal, LocalDateTime le) {
        reserver(notificationId, canal, le);
    }

    /** Tentatives tracées, dans l'ordre. */
    public List<Tentative> tentatives() {
        return List.copyOf(tentatives);
    }

    private Set<CanalNotification> canauxReserves(UUID notificationId) {
        return reserves.getOrDefault(notificationId, EnumSet.noneOf(CanalNotification.class));
    }

    /** Le prochain canal que le domaine désignerait, utile pour arranger un test sans rejouer la règle. */
    public Optional<CanalNotification> prochainCanal(UUID notificationId, LocalDateTime maintenant) {
        return etat(notificationId).flatMap(etat -> EscaladeNotification.prochainCanal(etat, maintenant));
    }
}
