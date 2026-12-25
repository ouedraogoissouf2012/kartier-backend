package com.kartier.application.port.in;

import java.util.List;
import java.util.UUID;

/**
 * Séquestres que la tâche planifiée doit faire changer (#5), selon l'horloge de l'application : un lot borné, le plus
 * ancien d'abord ; le reste au passage suivant.
 */
public interface ListerSequestresARegulariserUseCase {

    List<UUID> execute();
}
