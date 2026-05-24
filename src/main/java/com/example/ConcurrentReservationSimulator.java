package com.example;

import com.example.model.Reservation;
import com.example.model.Salle;
import com.example.model.Utilisateur;
import com.example.service.ReservationService;
import com.example.service.ReservationServiceImpl;

import javax.persistence.EntityManager;
import javax.persistence.EntityManagerFactory;
import javax.persistence.OptimisticLockException;
import javax.persistence.Persistence;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;

public class ConcurrentReservationSimulator {

    private static final EntityManagerFactory emf =
            Persistence.createEntityManagerFactory("optimistic-locking-demo");
    private static final ReservationService reservationService = new ReservationServiceImpl(emf);

    public static void main(String[] args) throws InterruptedException {

        // ── Étape 1 : initialisation des données ──────────────────────────
        initData();

        // ── Étape 2 : conflit sans retry ──────────────────────────────────
        System.out.println("\n========================================");
        System.out.println("  Simulation d'un conflit SANS retry");
        System.out.println("========================================");
        simulateConcurrentReservationConflict();

        // ── Étape 3 : réinitialisation + conflit avec retry ───────────────
        System.out.println("\n========================================");
        System.out.println("  Simulation d'un conflit AVEC retry");
        System.out.println("========================================");
        simulateConcurrentReservationConflictWithRetry();

        emf.close();
    }

    // ─────────────────────────────────────────────────────────────────────
    //  Initialisation des données
    // ─────────────────────────────────────────────────────────────────────
    private static void initData() {
        EntityManager em = emf.createEntityManager();
        try {
            em.getTransaction().begin();

            Utilisateur u1 = new Utilisateur("Dupont", "Jean", "jean.dupont@example.com");
            Utilisateur u2 = new Utilisateur("Martin", "Sophie", "sophie.martin@example.com");
            Salle salle = new Salle("Salle A101", 30);
            salle.setDescription("Salle de réunion équipée d'un projecteur");

            em.persist(u1);
            em.persist(u2);
            em.persist(salle);

            Reservation reservation = new Reservation(
                    LocalDateTime.now().plusDays(1).withHour(10).withMinute(0).withSecond(0).withNano(0),
                    LocalDateTime.now().plusDays(1).withHour(12).withMinute(0).withSecond(0).withNano(0),
                    "Réunion d'équipe"
            );
            reservation.setUtilisateur(u1);
            reservation.setSalle(salle);
            em.persist(reservation);

            em.getTransaction().commit();
            System.out.println("Données initialisées avec succès !");
            System.out.println("Réservation créée : " + reservation);
        } catch (Exception e) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            e.printStackTrace();
        } finally {
            em.close();
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    //  Simulation SANS retry
    // ─────────────────────────────────────────────────────────────────────
    private static void simulateConcurrentReservationConflict() throws InterruptedException {

        Optional<Reservation> reservationOpt = reservationService.findById(1L);
        if (!reservationOpt.isPresent()) {
            System.out.println("Réservation non trouvée !");
            return;
        }
        System.out.println("Réservation récupérée : " + reservationOpt.get());

        CountDownLatch latch = new CountDownLatch(1);

        Thread thread1 = new Thread(() -> {
            try {
                latch.await();
                Reservation r1 = reservationService.findById(1L).get();
                System.out.println("[Thread 1] Récupérée, version = " + r1.getVersion());

                // Simule un traitement long → Thread 2 a le temps de commit avant lui
                Thread.sleep(1000);

                r1.setMotif("Réunion modifiée par Thread 1");
                try {
                    reservationService.update(r1);
                    System.out.println("[Thread 1] Mise à jour réussie !");
                } catch (OptimisticLockException e) {
                    System.out.println("[Thread 1] OptimisticLockException détectée ! Mise à jour annulée.");
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }, "Thread-1");

        Thread thread2 = new Thread(() -> {
            try {
                latch.await();
                Reservation r2 = reservationService.findById(1L).get();
                System.out.println("[Thread 2] Récupérée, version = " + r2.getVersion());

                // Modification immédiate → commit en premier
                r2.setDateDebut(r2.getDateDebut().plusHours(1));
                r2.setDateFin(r2.getDateFin().plusHours(1));
                try {
                    reservationService.update(r2);
                    System.out.println("[Thread 2] Mise à jour réussie !");
                } catch (OptimisticLockException e) {
                    System.out.println("[Thread 2] OptimisticLockException détectée ! Mise à jour annulée.");
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }, "Thread-2");

        thread1.start();
        thread2.start();
        latch.countDown();      // Les deux threads partent en même temps
        thread1.join();
        thread2.join();

        reservationService.findById(1L).ifPresent(r -> {
            System.out.println("\n--- État final (sans retry) ---");
            System.out.println("Motif     : " + r.getMotif());
            System.out.println("Début     : " + r.getDateDebut());
            System.out.println("Fin       : " + r.getDateFin());
            System.out.println("Version   : " + r.getVersion());
        });
    }

    // ─────────────────────────────────────────────────────────────────────
    //  Simulation AVEC retry
    // ─────────────────────────────────────────────────────────────────────
    private static void simulateConcurrentReservationConflictWithRetry() throws InterruptedException {

        OptimisticLockingRetryHandler retryHandler =
                new OptimisticLockingRetryHandler(reservationService, 3);

        CountDownLatch latch = new CountDownLatch(1);

        Thread thread1 = new Thread(() -> {
            try {
                latch.await();
                retryHandler.executeWithRetry(1L, r -> {
                    System.out.println("[Thread 1] Modification du motif...");
                    r.setMotif("Réunion modifiée par Thread 1 (avec retry)");
                    try { Thread.sleep(1000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                });
            } catch (Exception e) {
                System.out.println("[Thread 1] Exception finale : " + e.getMessage());
            }
        }, "Thread-1-retry");

        Thread thread2 = new Thread(() -> {
            try {
                latch.await();
                retryHandler.executeWithRetry(1L, r -> {
                    System.out.println("[Thread 2] Modification des dates...");
                    r.setDateDebut(r.getDateDebut().plusHours(2));
                    r.setDateFin(r.getDateFin().plusHours(2));
                });
            } catch (Exception e) {
                System.out.println("[Thread 2] Exception finale : " + e.getMessage());
            }
        }, "Thread-2-retry");

        thread1.start();
        thread2.start();
        latch.countDown();
        thread1.join();
        thread2.join();

        reservationService.findById(1L).ifPresent(r -> {
            System.out.println("\n--- État final (avec retry) ---");
            System.out.println("Motif     : " + r.getMotif());
            System.out.println("Début     : " + r.getDateDebut());
            System.out.println("Fin       : " + r.getDateFin());
            System.out.println("Version   : " + r.getVersion());
        });
    }
}
