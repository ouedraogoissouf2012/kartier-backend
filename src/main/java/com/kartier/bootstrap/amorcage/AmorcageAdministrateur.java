package com.kartier.bootstrap.amorcage;

import com.kartier.application.port.in.AmorcerAdministrateurUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Au démarrage, amorce l'administrateur depuis {@code KARTIER_ADMIN_EMAIL} et {@code KARTIER_ADMIN_MOT_DE_PASSE}
 * (#23) : le mot de passe ne vit plus dans une migration SQL. Sans ces variables, rien n'est fait ; avec une
 * seule des deux, ou une valeur refusée par le use case, l'application ne démarre pas.
 */
@Component
public class AmorcageAdministrateur implements ApplicationRunner {

    private static final Logger LOG = LoggerFactory.getLogger(AmorcageAdministrateur.class);

    private final AmorcerAdministrateurUseCase amorcerAdministrateur;
    private final String email;
    private final String motDePasse;

    public AmorcageAdministrateur(AmorcerAdministrateurUseCase amorcerAdministrateur,
                                  @Value("${kartier.admin.email:}") String email,
                                  @Value("${kartier.admin.mot-de-passe:}") String motDePasse) {
        this.amorcerAdministrateur = amorcerAdministrateur;
        this.email = email == null ? "" : email.trim();
        this.motDePasse = motDePasse == null ? "" : motDePasse;
    }

    @Override
    public void run(ApplicationArguments args) {
        boolean emailFourni = !email.isEmpty();
        boolean motDePasseFourni = !motDePasse.isBlank();
        if (!emailFourni && !motDePasseFourni) {
            LOG.info("Amorçage administrateur : non configuré (KARTIER_ADMIN_EMAIL absent)");
            return;
        }
        if (emailFourni != motDePasseFourni) {
            throw new IllegalStateException(
                "KARTIER_ADMIN_EMAIL et KARTIER_ADMIN_MOT_DE_PASSE doivent être définis ensemble");
        }
        AmorcerAdministrateurUseCase.Resultat resultat =
            amorcerAdministrateur.execute(new AmorcerAdministrateurUseCase.Command(email, motDePasse));
        LOG.info("Amorçage administrateur {} : {}", email, resultat);
    }
}
