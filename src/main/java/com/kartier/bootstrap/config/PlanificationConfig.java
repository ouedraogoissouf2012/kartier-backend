package com.kartier.bootstrap.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Active les tâches planifiées ({@code @Scheduled}) de l'application : purge des positions de suivi expirées (#11),
 * régularisation des séquestres et transmission de leurs règlements (#5).
 * Chaque tâche est idempotente : plusieurs instances de l'application peuvent la lancer en même temps.
 */
@Configuration
@EnableScheduling
public class PlanificationConfig {
}
