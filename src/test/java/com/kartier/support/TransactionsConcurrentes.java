package com.kartier.support;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Supplier;

import static java.util.concurrent.TimeUnit.SECONDS;

/**
 * Deux transactions réellement concurrentes sur PostgreSQL : la seconde est lancée pendant que la première est
 * ouverte, et l'on attend que PostgreSQL la montre <b>bloquée sur un verrou</b> avant de valider la première. Sans
 * ce blocage constaté, un test ne prouverait que le cas séquentiel. Même procédé que {@code DevisPersistenceAdapterIT}.
 */
public final class TransactionsConcurrentes {

    private final TransactionTemplate transaction;
    private final JdbcTemplate jdbc;

    public TransactionsConcurrentes(TransactionTemplate transaction, JdbcTemplate jdbc) {
        this.transaction = transaction;
        this.jdbc = jdbc;
    }

    /** @return l'exception levée par la seconde transaction, ou {@code null} si elle a réussi */
    public Throwable jouer(Supplier<Object> premiere, Supplier<Object> seconde) throws Exception {
        CountDownLatch premiereEcrite = new CountDownLatch(1);
        CountDownLatch validerLaPremiere = new CountDownLatch(1);
        ExecutorService fils = Executors.newFixedThreadPool(2);
        try {
            Future<Object> enCours = fils.submit(() -> transaction.execute(statut -> {
                Object resultat = premiere.get();
                premiereEcrite.countDown();
                attendre(validerLaPremiere);
                return resultat;
            }));
            if (!premiereEcrite.await(30, SECONDS)) {
                throw new AssertionError("la première écriture n'a pas eu lieu");
            }
            Future<Object> bloquee = fils.submit(() -> transaction.execute(statut -> seconde.get()));
            attendreUneTransactionBloqueeSurUnVerrou();
            validerLaPremiere.countDown();
            enCours.get(30, SECONDS);
            try {
                bloquee.get(30, SECONDS);
                return null;
            } catch (ExecutionException echec) {
                return echec.getCause();
            }
        } finally {
            validerLaPremiere.countDown();
            fils.shutdownNow();
        }
    }

    private void attendreUneTransactionBloqueeSurUnVerrou() throws InterruptedException {
        long limite = System.nanoTime() + SECONDS.toNanos(30);
        while (System.nanoTime() < limite) {
            Integer bloquees = jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity "
                + "WHERE datname = current_database() AND wait_event_type = 'Lock'", Integer.class);
            if (bloquees != null && bloquees > 0) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("la seconde transaction n'a jamais attendu de verrou : le test ne prouverait rien");
    }

    private static void attendre(CountDownLatch signal) {
        try {
            if (!signal.await(30, SECONDS)) {
                throw new IllegalStateException("signal non reçu dans le délai");
            }
        } catch (InterruptedException interruption) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interruption);
        }
    }
}
