package com.kartier.application.port.in;

import java.util.List;
import java.util.UUID;

/**
 * Les notifications dont un barreau de la cascade peut être dû (#39), la plus ancienne d'abord, bornées à un lot :
 * la planification les escalade une à une, chacune dans sa propre transaction.
 */
public interface ListerNotificationsAEscaladerUseCase {

    List<UUID> execute();
}
