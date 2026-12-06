package fr.tlne.api.auth;

import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

/**
 * Borne le nombre de calculs BCrypt simultanés (environ 100 ms de CPU chacun) :
 * une rafale de tentatives ne peut pas saturer le processeur du VPS partagé.
 */
@Component
public class HashingGate {

    static final int SLOTS = 2;
    private final Semaphore slots = new Semaphore(SLOTS, true);

    /** Exécute le calcul, ou lève {@link BusyException} si le serveur est déjà occupé. */
    public <T> T run(Supplier<T> work) {
        boolean acquired;
        try {
            acquired = slots.tryAcquire(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusyException();
        }
        if (!acquired) throw new BusyException();
        try {
            return work.get();
        } finally {
            slots.release();
        }
    }

    public static class BusyException extends RuntimeException {
        public BusyException() {
            super("Trop de connexions simultanées", null, false, false);
        }
    }
}
