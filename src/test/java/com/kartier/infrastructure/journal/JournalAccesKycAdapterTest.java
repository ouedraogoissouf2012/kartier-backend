package com.kartier.infrastructure.journal;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.kartier.domain.model.kyc.StatutKyc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Journal d'audit KYC (#8) : une ligne par lecture de pièce et par décision, sur un journal dédié que l'exploitant
 * peut router à part. Seuls des identifiants techniques y figurent : ni nom, ni email, ni clé de stockage.
 */
class JournalAccesKycAdapterTest {

    private static final UUID ADMIN = UUID.fromString("aaaaaaaa-0000-0000-0000-00000000000a");
    private static final UUID PRESTATAIRE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");

    private final Logger journal = (Logger) LoggerFactory.getLogger("com.kartier.audit.kyc");
    private final ListAppender<ILoggingEvent> lignes = new ListAppender<>();
    private final JournalAccesKycAdapter adapter = new JournalAccesKycAdapter();

    @BeforeEach
    void ecouter() {
        lignes.start();
        journal.addAppender(lignes);
    }

    @AfterEach
    void arreter() {
        journal.detachAppender(lignes);
    }

    @Test
    @DisplayName("lecture d'une pièce : une ligne INFO avec l'administrateur et le prestataire, rien d'autre")
    void documentConsulte() {
        adapter.documentConsulte(ADMIN, PRESTATAIRE);

        assertThat(lignes.list).singleElement().satisfies(ligne -> {
            assertThat(ligne.getLevel()).isEqualTo(Level.INFO);
            assertThat(ligne.getLoggerName()).isEqualTo("com.kartier.audit.kyc");
            assertThat(ligne.getFormattedMessage())
                .isEqualTo("kyc.document.consulte admin=" + ADMIN + " prestataire=" + PRESTATAIRE);
        });
    }

    @Test
    @DisplayName("décision : une ligne INFO avec l'administrateur, le prestataire et la décision, sans le motif")
    void decisionPrise() {
        adapter.decisionPrise(ADMIN, PRESTATAIRE, StatutKyc.REJECTED);

        assertThat(lignes.list).singleElement().satisfies(ligne -> {
            assertThat(ligne.getLevel()).isEqualTo(Level.INFO);
            assertThat(ligne.getFormattedMessage())
                .isEqualTo("kyc.decision admin=" + ADMIN + " prestataire=" + PRESTATAIRE + " decision=REJECTED");
        });
    }
}
