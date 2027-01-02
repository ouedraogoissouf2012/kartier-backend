package com.kartier.domain.model.notification;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Les canaux de la cascade (#39) : leur ordre, leur délai et ce qui les distingue de la boîte de réception. */
class CanalNotificationTest {

    @ParameterizedTest
    @EnumSource(CanalNotification.class)
    @DisplayName("chaque canal a un libellé non vide, affichable dans les préférences")
    void chaqueCanalAUnLibelle(CanalNotification canal) {
        assertThat(canal.libelle()).isNotBlank();
    }

    @Test
    @DisplayName("la cascade est ordonnée : in-app, push, SMS, WhatsApp")
    void ordreDeLaCascade() {
        assertThat(CanalNotification.values()).containsExactly(CanalNotification.IN_APP, CanalNotification.PUSH,
            CanalNotification.SMS, CanalNotification.WHATSAPP);
    }

    @Test
    @DisplayName("les délais dérivent tous du pas d'escalade : 0, 0, un pas, deux pas")
    void delaisDerivesDuPas() {
        Duration pas = CanalNotification.PAS_D_ESCALADE;

        assertThat(CanalNotification.IN_APP.delaiApresCreation()).isEqualTo(Duration.ZERO);
        assertThat(CanalNotification.PUSH.delaiApresCreation()).isEqualTo(Duration.ZERO);
        assertThat(CanalNotification.SMS.delaiApresCreation()).isEqualTo(pas);
        assertThat(CanalNotification.WHATSAPP.delaiApresCreation()).isEqualTo(pas.multipliedBy(2));
    }

    @Test
    @DisplayName("le pas d'escalade et la fenêtre sont ceux décidés : 30 minutes et 24 heures (ADR 0018)")
    void valeursDecidees() {
        assertThat(CanalNotification.PAS_D_ESCALADE).isEqualTo(Duration.ofMinutes(30));
        assertThat(CanalNotification.FENETRE_D_ESCALADE).isEqualTo(Duration.ofHours(24));
    }

    @Test
    @DisplayName("la boîte de réception n'est ni refusable ni escaladée ; les autres canaux sont les deux")
    void laBoiteDeReceptionEstAPart() {
        assertThat(CanalNotification.IN_APP.estFacultatif()).isFalse();
        assertThat(CanalNotification.IN_APP.estEscalade()).isFalse();
        for (CanalNotification canal : CanalNotification.values()) {
            if (canal != CanalNotification.IN_APP) {
                assertThat(canal.estFacultatif()).as("%s refusable", canal).isTrue();
                assertThat(canal.estEscalade()).as("%s escaladé", canal).isTrue();
            }
        }
    }

    /**
     * Les délais doivent croître dans l'ordre de déclaration : c'est cet ordre que l'escalade suit, et un canal
     * inséré au mauvais endroit ferait monter la cascade à l'envers sans qu'aucun autre test ne le voie.
     */
    @Test
    @DisplayName("les délais croissent dans l'ordre de déclaration")
    void delaisCroissants() {
        List<Duration> delais = Arrays.stream(CanalNotification.values())
            .map(CanalNotification::delaiApresCreation)
            .toList();

        assertThat(delais).isSorted();
    }

    @Test
    @DisplayName("les canaux escaladés sont exactement ceux que la planification envoie")
    void canauxEscalades() {
        assertThat(CanalNotification.escalades())
            .containsExactly(CanalNotification.PUSH, CanalNotification.SMS, CanalNotification.WHATSAPP);
    }
}
