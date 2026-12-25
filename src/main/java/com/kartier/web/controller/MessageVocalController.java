package com.kartier.web.controller;

import com.kartier.application.port.in.EcouterMessageVocalUseCase;
import com.kartier.application.port.in.EnvoyerMessageVocalUseCase;
import com.kartier.domain.exception.MessageVocalTropVolumineuxException;
import com.kartier.domain.model.Message;
import com.kartier.domain.model.audio.EnregistrementVocal;
import com.kartier.web.dto.response.AudioResponse;
import com.kartier.web.dto.response.MessageResponse;
import com.kartier.web.websocket.DestinationsStomp;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URI;
import java.util.UUID;

/**
 * Messages vocaux du chat (#12). Seuls les participants d'une conversation envoient et écoutent ; l'identité vient
 * toujours du jeton.
 *
 * <p>Envoi : formulaire multipart, champ {@code conversationId} et partie {@code audio}. Seuls les octets du fichier
 * sont transmis : le nom, le {@code Content-Type} annoncé et toute durée déclarée sont ignorés ; le format et la durée
 * sont déterminés par le serveur. Le message enregistré est diffusé ensuite aux abonnés de la conversation, sous la
 * même forme que la réponse. Refus : 400 fichier vide, format non accepté, structure illisible ou durée au-delà de
 * 60 s, partie ou champ absent ; 403 conversation inexistante ou d'autrui ; 413 au-delà de 2 Mo ; 415 requête non
 * multipart.
 *
 * <p>Écoute : flux binaire du fichier, jamais une URL ; type réel, {@code nosniff}, aucune mise en cache (donnée
 * privée), politique de contenu qui interdit tout script si le lien est ouvert dans un navigateur. Les requêtes
 * {@code Range} sont servies (206, ou 416 hors du fichier) : un lecteur avance ainsi dans l'enregistrement. Refus :
 * 403 message inexistant ou d'autrui, 404 message texte d'une conversation du lecteur.
 */
@RestController
@RequestMapping(AudioResponse.CHEMIN)
@RequiredArgsConstructor
@Tag(name = "Messages vocaux", description = "Envoi et écoute des messages vocaux du chat")
@SecurityRequirement(name = "bearerAuth")
public class MessageVocalController {

    private final EnvoyerMessageVocalUseCase envoyerMessageVocal;
    private final EcouterMessageVocalUseCase ecouterMessageVocal;
    private final SimpMessagingTemplate messagingTemplate;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Envoyer un message vocal (champ « conversationId », partie « audio » : M4A/AAC, Ogg/Opus ou "
        + "MP3, 2 Mo et 60 s au plus) ; diffusé ensuite sur /topic/conversation.{id}")
    public ResponseEntity<MessageResponse> envoyer(@RequestParam("conversationId") UUID conversationId,
                                                   @RequestPart("audio") MultipartFile audio,
                                                   Authentication auth) throws IOException {
        // Partie trop lourde : refusée avant d'en copier les octets.
        if (audio.getSize() > EnregistrementVocal.TAILLE_MAX_OCTETS) {
            throw new MessageVocalTropVolumineuxException();
        }
        Message envoye = envoyerMessageVocal.execute(
            new EnvoyerMessageVocalUseCase.Command(conversationId, utilisateur(auth), audio.getBytes()));
        MessageResponse reponse = MessageResponse.from(envoye);

        // Après l'enregistrement : la transaction du use case est validée, un abonné ne reçoit jamais un message absent.
        messagingTemplate.convertAndSend(DestinationsStomp.conversation(envoye.getConversationId()), reponse);

        return ResponseEntity.created(URI.create(reponse.audio().url())).body(reponse);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Écouter un message vocal (flux binaire, requêtes Range acceptées) ; {id} : l'identifiant du message")
    public ResponseEntity<Resource> ecouter(@PathVariable UUID id, Authentication auth) {
        EnregistrementVocal enregistrement = ecouterMessageVocal.execute(new EcouterMessageVocalUseCase.Query(id, utilisateur(auth)));
        // Une ressource (et non un tableau d'octets) : Spring MVC sert alors les requêtes Range (206, 416).
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(enregistrement.format().typeMime()))
            .cacheControl(CacheControl.noStore())
            .header("X-Content-Type-Options", "nosniff")
            .header("Content-Security-Policy", "default-src 'none'; sandbox")
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                .filename("message-vocal-" + id + "." + enregistrement.format().extension())
                .build()
                .toString())
            .body(new ByteArrayResource(enregistrement.contenu()));
    }

    private static UUID utilisateur(Authentication auth) {
        return UUID.fromString(auth.getName());
    }
}
