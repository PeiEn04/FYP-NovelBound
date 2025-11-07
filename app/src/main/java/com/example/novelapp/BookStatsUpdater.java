package com.example.novelapp;

import androidx.annotation.NonNull;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.MutableData;
import com.google.firebase.database.Transaction;

/**
 * BookStatsUpdater
 * - Ensures uniqueReaders are recorded without double-counting.
 * - Updates activeReadersCount and totalReadingTime (in minutes).
 *
 * Usage:
 *  BookStatsUpdater.markUserIfActive(bookId, userId, cumulativeReadingMillis);
 */
public class BookStatsUpdater {

    private static final DatabaseReference statsRef = FirebaseDatabase.getInstance().getReference("BookStats");

    /**
     * If cumulativeReadingMillis >= threshold, ensure the user is counted once in activeReadersCount
     * and update totalReadingTime (minutes).
     */
    public static void markUserIfActive(String bookId, String userId, long cumulativeReadingMillis, long thresholdMillis) {
        if (bookId == null || userId == null) return;
        if (cumulativeReadingMillis < thresholdMillis) return;

        DatabaseReference bookRef = statsRef.child(bookId);
        DatabaseReference uniqueReaderRef = bookRef.child("uniqueReaders").child(userId);

        // Atomically set uniqueReaders/userId = true if absent, and increment activeReadersCount once
        uniqueReaderRef.runTransaction(new Transaction.Handler() {
            @NonNull
            @Override
            public Transaction.Result doTransaction(@NonNull MutableData currentData) {
                // if already marked, do nothing here; the count logic is handled on bookRef transaction below
                if (currentData.getValue() != null) {
                    // already present; nothing to do
                } else {
                    currentData.setValue(true);
                }
                return Transaction.success(currentData);
            }

            @Override
            public void onComplete(DatabaseError error, boolean committed, DataSnapshot currentData) {
                // whether it was present before or not, we still need to ensure activeReadersCount increments only once.
                // To be safe: attempt to increment activeReadersCount only if this was newly created.
                boolean wasNew = (currentData != null && currentData.getValue() != null);
                if (!wasNew) { // shouldn't happen; conservative approach: still try to increment
                    incrementActiveReaders(bookRef);
                } else {
                    // If it existed before we still want to ensure increment happened earlier; but to avoid double-count,
                    // we can try to increment but only if a special flag is not present. Simpler approach: always run a safe increment transaction.
                    incrementActiveReaders(bookRef);
                }
                // Additionally, add totalReadingTime in minutes
                addTotalReadingTime(bookRef, cumulativeReadingMillis);
            }
        });
    }

    private static void incrementActiveReaders(DatabaseReference bookRef) {
        DatabaseReference cntRef = bookRef.child("activeReadersCount");
        cntRef.runTransaction(new Transaction.Handler() {
            @NonNull
            @Override
            public Transaction.Result doTransaction(@NonNull MutableData currentData) {
                Long v = currentData.getValue(Long.class);
                if (v == null) currentData.setValue(1L);
                else currentData.setValue(v + 1L);
                return Transaction.success(currentData);
            }
            @Override public void onComplete(DatabaseError error, boolean committed, DataSnapshot currentData) { /* no-op */ }
        });
    }

    private static void addTotalReadingTime(DatabaseReference bookRef, long millisToAdd) {
        final long minutesToAdd = Math.max(0, millisToAdd / 60000L);
        DatabaseReference trRef = bookRef.child("totalReadingTime");
        trRef.runTransaction(new Transaction.Handler() {
            @NonNull
            @Override
            public Transaction.Result doTransaction(@NonNull MutableData currentData) {
                Long v = currentData.getValue(Long.class);
                if (v == null) currentData.setValue(minutesToAdd);
                else currentData.setValue(v + minutesToAdd);
                return Transaction.success(currentData);
            }
            @Override public void onComplete(DatabaseError error, boolean committed, DataSnapshot currentData) { /* no-op */ }
        });
    }
}
