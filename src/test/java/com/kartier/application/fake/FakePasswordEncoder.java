package com.kartier.application.fake;

import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Hachage déterministe et lisible pour les tests unitaires : {@code "secret"} devient
 * {@code "empreinte:secret"}. Permet de vérifier qu'un mot de passe n'est jamais stocké en clair
 * sans dépendre du coût de BCrypt.
 */
public class FakePasswordEncoder implements PasswordEncoder {

    private static final String PREFIXE = "empreinte:";

    @Override
    public String encode(CharSequence motDePasse) {
        return PREFIXE + motDePasse;
    }

    @Override
    public boolean matches(CharSequence motDePasse, String empreinte) {
        return empreinte != null && empreinte.equals(PREFIXE + motDePasse);
    }
}
