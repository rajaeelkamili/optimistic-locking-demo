# TP 6 – Optimistic Locking avec JPA/Hibernate et @Version

## Description

Ce projet Maven démontre le mécanisme d'**optimistic locking** en JPA/Hibernate via l'annotation `@Version`.
Il simule deux threads concurrents qui tentent de modifier la même réservation, provoquant volontairement un conflit,
puis montre comment le gérer avec une stratégie de **retry à backoff exponentiel**.

## Structure du projet

```
optimistic-locking-demo/
├── pom.xml
└── src/main/
    ├── java/com/example/
    │   ├── model/
    │   │   ├── Utilisateur.java
    │   │   ├── Salle.java
    │   │   └── Reservation.java          ← contient @Version
    │   ├── service/
    │   │   ├── ReservationService.java
    │   │   └── ReservationServiceImpl.java
    │   ├── OptimisticLockingRetryHandler.java
    │   └── ConcurrentReservationSimulator.java   ← main
    └── resources/META-INF/
        └── persistence.xml
```

## Prérequis

- JDK 8 ou supérieur
- Maven 3.x

## Lancement

```bash
mvn clean compile exec:java
```

Ou depuis votre IDE, exécuter directement `ConcurrentReservationSimulator`.

## Ce que vous allez observer

1. **Sans retry** : Thread 2 commit en premier → Thread 1 lève une `OptimisticLockException` et sa mise à jour est perdue.
2. **Avec retry** : le thread qui échoue recharge la réservation (nouvelle version) et réessaie jusqu'à 3 fois avec un délai croissant.

## Exercices supplémentaires (voir TP)

1. Remplacer `Long version` par `Timestamp version`
2. Implémenter une résolution manuelle via console
3. Ajouter une validation anti-chevauchement de créneaux
4. Améliorer le backoff (jitter aléatoire)
5. Comparer avec le pessimistic locking (`LockModeType.PESSIMISTIC_WRITE`)
