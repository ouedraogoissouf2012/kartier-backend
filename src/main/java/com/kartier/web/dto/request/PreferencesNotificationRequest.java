package com.kartier.web.dto.request;

import com.kartier.domain.model.notification.CanalNotification;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Corps de {@code PUT /api/v1/notifications/preferences}. Seuls les canaux cités changent : un client qui n'en
 * connaît pas encore un ne l'écrase pas. L'utilisateur n'y figure pas — c'est celui du jeton.
 *
 * <p>La boîte de réception n'est pas proposée : elle ne se refuse pas, et l'accepter n'a aucun effet. Un client qui
 * l'enverrait tout de même à {@code true} est accepté ; à {@code false}, il est refusé (400).
 *
 * @param push     accepter les notifications push, ou {@code null} pour ne pas y toucher
 * @param sms      accepter les SMS, ou {@code null} pour ne pas y toucher
 * @param whatsapp accepter WhatsApp, ou {@code null} pour ne pas y toucher
 */
public record PreferencesNotificationRequest(
    @Schema(description = "Accepter les notifications push ; absent pour ne pas y toucher")
    Boolean push,
    @Schema(description = "Accepter les SMS, envoyés si la notification reste non lue ; absent pour ne pas y toucher")
    Boolean sms,
    @Schema(description = "Accepter WhatsApp, envoyé si la notification reste non lue ; absent pour ne pas y toucher")
    Boolean whatsapp
) {
    /** Les réglages donnés, les absents exclus : le use case ne modifie que les canaux cités. */
    public Map<CanalNotification, Boolean> reglages() {
        Map<CanalNotification, Boolean> reglages = new LinkedHashMap<>();
        if (push != null) {
            reglages.put(CanalNotification.PUSH, push);
        }
        if (sms != null) {
            reglages.put(CanalNotification.SMS, sms);
        }
        if (whatsapp != null) {
            reglages.put(CanalNotification.WHATSAPP, whatsapp);
        }
        return reglages;
    }
}
