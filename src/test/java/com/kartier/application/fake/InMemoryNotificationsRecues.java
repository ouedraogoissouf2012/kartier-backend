package com.kartier.application.fake;

import com.kartier.application.port.out.LoadNotificationsRecuesPort;
import com.kartier.application.port.out.MarkNotificationsLuesPort;
import com.kartier.domain.model.NotificationRecue;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Boîte de réception in-app en mémoire (substitut LSP de {@code NotificationsRecuesPersistenceAdapter}).
 * Respecte le contrat du port : notifications d'un destinataire, les plus récentes d'abord.
 */
public class InMemoryNotificationsRecues implements LoadNotificationsRecuesPort, MarkNotificationsLuesPort {

    private record Entree(UUID destinataireId, NotificationRecue notification) {}

    private final List<Entree> entrees = new ArrayList<>();

    public void existe(UUID destinataireId, NotificationRecue notification) {
        entrees.add(new Entree(destinataireId, notification));
    }

    @Override
    public List<NotificationRecue> findByDestinataire(UUID destinataireId) {
        return de(destinataireId).stream()
            .sorted(Comparator.comparing(NotificationRecue::createdAt).reversed())
            .toList();
    }

    @Override
    public long countNonLues(UUID destinataireId) {
        return de(destinataireId).stream().filter(n -> !n.lue()).count();
    }

    @Override
    public void marquerToutesLues(UUID destinataireId) {
        entrees.replaceAll(e -> e.destinataireId().equals(destinataireId)
            ? new Entree(destinataireId, lue(e.notification()))
            : e);
    }

    /** Notifications du destinataire, dans l'ordre d'ajout (assertions des tests). */
    public List<NotificationRecue> de(UUID destinataireId) {
        return entrees.stream()
            .filter(e -> e.destinataireId().equals(destinataireId))
            .map(Entree::notification)
            .toList();
    }

    private static NotificationRecue lue(NotificationRecue n) {
        return new NotificationRecue(n.id(), n.titre(), n.message(), true, n.createdAt());
    }
}
