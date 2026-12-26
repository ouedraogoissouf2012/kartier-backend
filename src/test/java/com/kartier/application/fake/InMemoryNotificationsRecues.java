package com.kartier.application.fake;

import com.kartier.application.fake.PagesEnMemoire.Sens;
import com.kartier.application.port.out.LoadNotificationsRecuesPort;
import com.kartier.application.port.out.MarkNotificationsLuesPort;
import com.kartier.domain.model.NotificationRecue;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Boîte de réception in-app en mémoire (substitut LSP de {@code NotificationsRecuesPersistenceAdapter}).
 * Respecte le contrat du port : notifications d'un destinataire, les plus récentes d'abord, par pages (#32).
 */
public class InMemoryNotificationsRecues implements LoadNotificationsRecuesPort, MarkNotificationsLuesPort {

    private record Entree(UUID destinataireId, NotificationRecue notification) {}

    private final List<Entree> entrees = new ArrayList<>();

    public void existe(UUID destinataireId, NotificationRecue notification) {
        entrees.add(new Entree(destinataireId, notification));
    }

    @Override
    public Tranche<NotificationRecue> findByDestinataire(UUID destinataireId, Pagination pagination) {
        return PagesEnMemoire.page(de(destinataireId), NotificationRecue::createdAt, NotificationRecue::id, Sens.DECROISSANT,
            pagination);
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
