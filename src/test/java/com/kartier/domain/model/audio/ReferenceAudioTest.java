package com.kartier.domain.model.audio;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Ce qu'un message vocal garde de son fichier (#12) : la clé opaque du stockage, le format, la durée mesurée. */
class ReferenceAudioTest {

    private static final String CLE = "3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f";

    @Test
    @DisplayName("durée exprimée à la milliseconde : la fraction est arrondie à la milliseconde supérieure")
    void arrondi() {
        assertThat(new ReferenceAudio(CLE, FormatAudio.OGG, Duration.ofNanos(1_000_001)).duree()).isEqualTo(Duration.ofMillis(2));
        assertThat(new ReferenceAudio(CLE, FormatAudio.OGG, Duration.ofMillis(60_500)).duree()).isEqualTo(Duration.ofMillis(60_500));
        assertThat(new ReferenceAudio(CLE, FormatAudio.OGG, Duration.ofNanos(1)).duree()).isEqualTo(Duration.ofMillis(1));
    }

    @Test
    @DisplayName("clé, format et durée obligatoires ; durée strictement positive")
    void invariants() {
        assertThatThrownBy(() -> new ReferenceAudio(null, FormatAudio.MP3, Duration.ofSeconds(1))).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ReferenceAudio(" ", FormatAudio.MP3, Duration.ofSeconds(1))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ReferenceAudio(CLE, null, Duration.ofSeconds(1))).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ReferenceAudio(CLE, FormatAudio.MP3, null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ReferenceAudio(CLE, FormatAudio.MP3, Duration.ZERO)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ReferenceAudio(CLE, FormatAudio.MP3, Duration.ofMillis(-1))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("la clé n'apparaît pas dans la représentation textuelle (journaux)")
    void cleAbsenteDesJournaux() {
        assertThat(new ReferenceAudio(CLE, FormatAudio.M4A, Duration.ofSeconds(3)).toString()).doesNotContain(CLE);
    }
}
