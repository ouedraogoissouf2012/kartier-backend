package com.kartier.application.service;

import com.kartier.application.port.in.CreateDemandeUseCase;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.application.port.out.NotificationPort;
import com.kartier.application.port.out.SaveDemandePort;
import com.kartier.domain.exception.AccesDemandeRefuseException;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Notification;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Création d'une demande par un client, adressée ou non à un prestataire. Les comptes sont relus en base avant toute
 * écriture (#24) : l'appelant doit être un client actif, quel que soit le rôle inscrit dans son jeton ; le prestataire
 * visé, s'il y en a un, un prestataire actif. L'appelant est contrôlé d'abord : un compte refusé n'apprend rien de celui
 * qu'il vise. Ces deux contrôles établissent le rôle de chaque participant, sur lequel reposent toutes les actions
 * suivantes sur la demande (statut, devis, litiges, séquestre, suivi, revue). Voir l'ADR 0007. La position, facultative,
 * est ensuite contrôlée par le domaine à la construction de la demande ({@code Demande.Builder#build}, #33) : un compte
 * refusé n'apprend rien de la validité de sa saisie.
 */
@Service
@Transactional
public class CreateDemandeService implements CreateDemandeUseCase {

    private final LoadUserPort loadUserPort;
    private final SaveDemandePort saveDemandePort;
    private final NotificationPort notificationPort;

    public CreateDemandeService(LoadUserPort loadUserPort,
                                SaveDemandePort saveDemandePort,
                                NotificationPort notificationPort) {
        this.loadUserPort = loadUserPort;
        this.saveDemandePort = saveDemandePort;
        this.notificationPort = notificationPort;
    }

    @Override
    public Demande execute(Command command) {
        User client = loadUserPort.findById(command.clientId())
            .filter(User::isClient)
            .orElseThrow(AccesDemandeRefuseException::reserveAuxClients);
        if (!client.isActif()) {
            throw AccesDemandeRefuseException.compteDesactive();
        }
        if (command.prestataireId() != null) {
            loadUserPort.findById(command.prestataireId())
                .filter(User::isPrestataire)
                .filter(User::isActif)
                .orElseThrow(AccesDemandeRefuseException::prestataireInaccessible);
        }

        Demande demande = Demande.builder()
            .clientId(client.getId())
            .prestataireId(command.prestataireId())
            .categorie(command.categorie())
            .titre(command.titre())
            .description(command.description())
            .adresse(command.adresse())
            .latitude(command.latitude())
            .longitude(command.longitude())
            .statut(StatutDemande.OUVERTE)
            .build();

        Demande saved = saveDemandePort.save(demande);

        // Notifier le prestataire
        if (command.prestataireId() != null) {
            notificationPort.send(new Notification(
                command.prestataireId(),
                "Nouvelle demande",
                "Vous avez reçu une nouvelle demande : " + command.titre()));
        }

        return saved;
    }
}
