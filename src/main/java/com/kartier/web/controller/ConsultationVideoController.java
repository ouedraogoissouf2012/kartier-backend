package com.kartier.web.controller;

import com.kartier.application.port.in.ConsulterSessionsVideoUseCase;
import com.kartier.application.port.in.OuvrirSessionVideoUseCase;
import com.kartier.application.port.in.RepondreSessionVideoUseCase;
import com.kartier.application.port.in.TerminerSessionVideoUseCase;
import com.kartier.application.port.in.TransmettreSignalVideoUseCase;
import com.kartier.domain.model.video.SessionVideo;
import com.kartier.web.dto.request.ReponseConsultation;
import com.kartier.web.dto.request.TransmettreSignalRequest;
import com.kartier.web.dto.response.SessionVideoResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Consultation vidéo pour devis à distance (#40, ADR 0019). L'acteur est toujours l'utilisateur du jeton
 * ({@link Authentication}), jamais une valeur du corps.
 *
 * <p><b>Choix technique</b> : WebRTC pair-à-pair, <b>signalisation par cette API REST</b>, diffusion par STOMP sur
 * {@code /topic/video.{sessionId}} (les deux participants seulement). Aucun média ne transite par le serveur, et
 * aucun fournisseur tiers n'héberge l'appel. La signalisation ne passe pas par un {@code SEND} STOMP parce que
 * {@code AutorisationStompInterceptor} les refuse tous par invariant documenté (#22) : un {@code SEND} serait
 * rediffusé tel quel par le broker, sans contrôle d'appartenance ni d'état. Chaque signal passe donc par un use
 * case qui vérifie l'appartenance, l'état de la session et la taille de la charge utile.
 *
 * <p>Refus : 400 saisie (type ou contenu de signal), 403 accès (tiers, mauvais rôle, session ou demande
 * inexistante), 409 état (demande close, session déjà ouverte, transition impossible, proposition expirée).
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Consultation vidéo",
    description = "Devis à distance : signalisation WebRTC entre le client et le prestataire d'une demande")
@SecurityRequirement(name = "bearerAuth")
public class ConsultationVideoController {

    private final OuvrirSessionVideoUseCase ouvrirSessionVideoUseCase;
    private final RepondreSessionVideoUseCase repondreSessionVideoUseCase;
    private final TerminerSessionVideoUseCase terminerSessionVideoUseCase;
    private final TransmettreSignalVideoUseCase transmettreSignalVideoUseCase;
    private final ConsulterSessionsVideoUseCase consulterSessionsVideoUseCase;

    @PostMapping("/demandes/{demandeId}/consultations-video")
    @Operation(summary = "Proposer une consultation vidéo (client ou prestataire de la demande) ; la réponse porte la "
        + "destination STOMP à laquelle s'abonner. Sans réponse sous 2 minutes, la proposition expire")
    public ResponseEntity<SessionVideoResponse> ouvrir(@PathVariable UUID demandeId, Authentication auth) {
        SessionVideo session = ouvrirSessionVideoUseCase.execute(
            new OuvrirSessionVideoUseCase.Command(demandeId, utilisateur(auth)));
        return ResponseEntity.status(HttpStatus.CREATED).body(SessionVideoResponse.de(session));
    }

    @GetMapping("/demandes/{demandeId}/consultations-video")
    @Operation(summary = "Journal des consultations vidéo de la demande (ses deux participants) : qui a proposé, qui "
        + "a répondu, quand, et combien de temps. Aucun contenu de signal n'y figure")
    public ResponseEntity<List<SessionVideoResponse>> journal(@PathVariable UUID demandeId, Authentication auth) {
        List<SessionVideo> sessions = consulterSessionsVideoUseCase.execute(
            new ConsulterSessionsVideoUseCase.Query(demandeId, utilisateur(auth)));
        return ResponseEntity.ok(sessions.stream().map(SessionVideoResponse::de).toList());
    }

    @PutMapping("/consultations-video/{sessionId}")
    @Operation(summary = "Rejoindre ou décliner une consultation proposée (la personne invitée uniquement)")
    public ResponseEntity<SessionVideoResponse> repondre(
        @PathVariable UUID sessionId,
        @RequestBody ReponseConsultation reponse,
        Authentication auth
    ) {
        SessionVideo session = repondreSessionVideoUseCase.execute(new RepondreSessionVideoUseCase.Command(
            sessionId, utilisateur(auth), reponse == null ? null : reponse.versStatut()));
        return ResponseEntity.ok(SessionVideoResponse.de(session));
    }

    @DeleteMapping("/consultations-video/{sessionId}")
    @Operation(summary = "Raccrocher, ou retirer sa proposition (l'un ou l'autre participant) ; c'est cette action qui "
        + "clôt la ligne du journal et en fixe la durée")
    public ResponseEntity<SessionVideoResponse> terminer(@PathVariable UUID sessionId, Authentication auth) {
        SessionVideo session = terminerSessionVideoUseCase.execute(
            new TerminerSessionVideoUseCase.Command(sessionId, utilisateur(auth)));
        return ResponseEntity.ok(SessionVideoResponse.de(session));
    }

    @PostMapping("/consultations-video/{sessionId}/signaux")
    @Operation(summary = "Relayer un signal de négociation (offre, réponse, candidat) à l'autre participant ; le "
        + "contenu n'est ni lu, ni enregistré, et est diffusé sur /topic/video.{sessionId}")
    public ResponseEntity<Void> transmettre(
        @PathVariable UUID sessionId,
        @Valid @RequestBody TransmettreSignalRequest request,
        Authentication auth
    ) {
        transmettreSignalVideoUseCase.execute(new TransmettreSignalVideoUseCase.Command(
            sessionId, utilisateur(auth), request.versSignal()));
        return ResponseEntity.accepted().build();
    }

    private static UUID utilisateur(Authentication auth) {
        return UUID.fromString(auth.getName());
    }
}
