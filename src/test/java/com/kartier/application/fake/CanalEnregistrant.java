package com.kartier.application.fake;

import com.kartier.application.port.out.CanalNotificationPort;
import com.kartier.domain.model.notification.CanalNotification;
import com.kartier.domain.model.notification.MessageANotifier;

import java.util.ArrayList;
import java.util.List;

/**
 * Adapter de canal qui enregistre ce qu'on lui demande d'envoyer, et répond ce qu'on lui a dit de répondre. Permet
 * de vérifier <b>quel</b> canal a été sollicité et <b>avec quoi</b>, ce qu'un canal toujours indisponible ne dirait
 * pas.
 */
public class CanalEnregistrant implements CanalNotificationPort {

    private final CanalNotification canal;
    private final List<MessageANotifier> envoyes = new ArrayList<>();
    private ResultatEnvoi reponse;

    private CanalEnregistrant(CanalNotification canal, ResultatEnvoi reponse) {
        this.canal = canal;
        this.reponse = reponse;
    }

    /** Un canal qui accepte tout, sous la référence donnée. */
    public static CanalEnregistrant quiAccepte(CanalNotification canal, String reference) {
        return new CanalEnregistrant(canal, new Envoye(reference));
    }

    /** Un canal qui n'envoie jamais rien, comme un fournisseur non configuré. */
    public static CanalEnregistrant indisponible(CanalNotification canal, String raison) {
        return new CanalEnregistrant(canal, new Indisponible(raison));
    }

    /** Change la réponse pour les envois suivants. */
    public void repond(ResultatEnvoi reponse) {
        this.reponse = reponse;
    }

    @Override
    public CanalNotification canal() {
        return canal;
    }

    @Override
    public ResultatEnvoi envoyer(MessageANotifier message) {
        envoyes.add(message);
        return reponse;
    }

    /** Messages reçus, dans l'ordre. */
    public List<MessageANotifier> envoyes() {
        return List.copyOf(envoyes);
    }
}
