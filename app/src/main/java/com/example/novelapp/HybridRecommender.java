package com.example.novelapp;

import androidx.annotation.NonNull;

import android.util.Log;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * HybridRecommender
 * - Inputs: Users/{userId}/preferences, UserInteractions/{userId}/{bookId}/readingDuration,
 *           BookStats/{bookId}, BookReviews/{bookId}/{reviewId}/rating
 * - Outputs: async callback with ordered List<Book>
 *
 * Notes:
 * - Tags are used with fuzzy match (contains, case-insensitive) for preference matching & collaborative similarity.
 * - Collaborative: we count other users who have cumulative readingDuration >= threshold for a book.
 *
 * IMPORTANT FIX:
 * Every Book we return now has bookId filled in using the Firebase key.
 * This unblocks:
 *   - NovelAdapter passing EXTRA_BOOK_ID to BookReadingActivity
 *   - BookReadingActivity/BookReaderFragment loading correct chapters
 *   - recordBookClick() / recordReadingSession() not crashing on .child(null)
 */
public class HybridRecommender {

    private static final String TAG = "HybridRecommender";

    private final DatabaseReference booksRef         = FirebaseDatabase.getInstance().getReference("Books");
    private final DatabaseReference usersRef         = FirebaseDatabase.getInstance().getReference("Users");
    private final DatabaseReference interactionsRef  = FirebaseDatabase.getInstance().getReference("UserInteractions");
    private final DatabaseReference reviewsRef       = FirebaseDatabase.getInstance().getReference("BookReviews");
    private final DatabaseReference statsRef         = FirebaseDatabase.getInstance().getReference("BookStats");

    // Tunable weights
    private static final double W_PREF     = 0.30;
    private static final double W_SIMILAR  = 0.25;
    private static final double W_ACTIVITY = 0.20;
    private static final double W_RATING   = 0.25;

    // reading threshold to consider a user as "read" a book (same as BookReadingActivity)
    private static final long MIN_READ_MS = BookReadingActivity.MIN_VALID_READING_TIME_MS;

    public interface Callback {
        void onSuccess(List<Book> recommended);
        void onFailure(Exception e);
    }

    /**
     * Fallback: recommend "popular" / "active" books globally if userId is null.
     * Uses BookStats to infer popularity/activity.
     *
     * CRITICAL FIX: ensure each Book has bookId set!
     */
    private void loadTopByActivity(int topN, Callback cb) {
        statsRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot statsSnap) {
                // activityScores maps bookId -> score
                Map<String, Double> activityScores = new HashMap<>();

                for (DataSnapshot b : statsSnap.getChildren()) {
                    long readers = 0L;
                    Object r = b.child("activeReadersCount").getValue();
                    if (r instanceof Long) {
                        readers = (Long) r;
                    } else if (r instanceof Integer) {
                        readers = ((Integer) r).longValue();
                    }

                    // simple squashing (tanh)
                    double score = Math.tanh(readers / 1000.0);
                    String bid = b.getKey();
                    if (bid != null) {
                        activityScores.put(bid, score);
                    }
                }

                booksRef.addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot booksSnap) {
                        List<ScoredBook> scored = new ArrayList<>();

                        for (DataSnapshot bSnap : booksSnap.getChildren()) {
                            Book b = bSnap.getValue(Book.class);
                            if (b == null) continue;

                            String bookId = bSnap.getKey();
                            if (bookId == null) continue;

                            // 🔥 critical fix
                            b.setBookId(bookId);

                            double s = activityScores.getOrDefault(bookId, 0.0);
                            scored.add(new ScoredBook(b, bookId, s));
                        }

                        // sort by score desc
                        Collections.sort(scored, (a, b) -> Double.compare(b.score, a.score));

                        // take topN books
                        List<Book> top = new ArrayList<>();
                        for (int i = 0; i < Math.min(topN, scored.size()); i++) {
                            top.add(scored.get(i).book);
                        }

                        cb.onSuccess(top);
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        cb.onFailure(error.toException());
                    }
                });
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                cb.onFailure(error.toException());
            }
        });
    }

    /**
     * Public entry:
     * - If userId == null -> fallback (global popular)
     * - Else -> personalized hybrid score
     */
    public void getRecommendations(String userId, int topN, Callback cb) {
        if (userId == null) {
            // fallback: no user personalization
            loadTopByActivity(topN, cb);
            return;
        }

        // 1) read user preferences
        usersRef.child(userId).child("preferences")
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot prefSnap) {

                        List<String> prefCats = new ArrayList<>();
                        List<String> prefTags = new ArrayList<>();
                        // NOTE: right now you're only filling prefCats but not prefTags;
                        // leaving logic as-is, just mirroring your original
                        if (prefSnap.exists()) {
                            for (DataSnapshot child : prefSnap.getChildren()) {
                                String value = child.getValue(String.class);
                                if (value != null && !value.trim().isEmpty()) {
                                    prefCats.add(value.trim());
                                }
                            }
                        }

                        // 2) read ALL interactions to build collaborative counts
                        interactionsRef.addListenerForSingleValueEvent(new ValueEventListener() {
                            @Override
                            public void onDataChange(@NonNull DataSnapshot interactionsSnap) {

                                // collaborativeCounts: bookId -> (# of other users who read >= MIN_READ_MS)
                                Map<String, Integer> collaborativeCounts = new HashMap<>();

                                for (DataSnapshot userSnap : interactionsSnap.getChildren()) {
                                    String otherUid = userSnap.getKey();
                                    if (otherUid == null || otherUid.equals(userId)) continue;

                                    for (DataSnapshot bookSnap : userSnap.getChildren()) {
                                        String bId = bookSnap.getKey();
                                        if (bId == null) continue;

                                        long dur = 0L;
                                        Object o = bookSnap.child("readingDuration").getValue();
                                        if (o instanceof Long) {
                                            dur = (Long) o;
                                        } else if (o instanceof Integer) {
                                            dur = ((Integer) o).longValue();
                                        }

                                        if (dur >= MIN_READ_MS) {
                                            collaborativeCounts.put(
                                                    bId,
                                                    collaborativeCounts.getOrDefault(bId, 0) + 1
                                            );
                                        }
                                    }
                                }

                                // 3) read Books, Reviews, Stats in nested callbacks
                                booksRef.addListenerForSingleValueEvent(new ValueEventListener() {
                                    @Override
                                    public void onDataChange(@NonNull DataSnapshot booksSnap) {
                                        reviewsRef.addListenerForSingleValueEvent(new ValueEventListener() {
                                            @Override
                                            public void onDataChange(@NonNull DataSnapshot reviewsSnap) {
                                                statsRef.addListenerForSingleValueEvent(new ValueEventListener() {
                                                    @Override
                                                    public void onDataChange(@NonNull DataSnapshot statsSnap) {

                                                        List<ScoredBook> scored = new ArrayList<>();

                                                        for (DataSnapshot bSnap : booksSnap.getChildren()) {
                                                            Book book = bSnap.getValue(Book.class);
                                                            if (book == null) continue;

                                                            String bookId = bSnap.getKey();
                                                            if (bookId == null) continue;

                                                            // 🔥 CRITICAL FIX:
                                                            // fill the model's bookId, so downstream code sees a real ID
                                                            book.setBookId(bookId);

                                                            // ---- preference match ----
                                                            double prefScore = preferenceMatchScore(book, prefCats, prefTags);

                                                            // ---- collaborative similarity ----
                                                            double collabRaw = collaborativeCounts.getOrDefault(bookId, 0);
                                                            double collabScore = Math.min(1.0, collabRaw / 10.0); // heuristic normalization

                                                            // ---- activity score ----
                                                            double activityScore = 0.0;
                                                            if (statsSnap.child(bookId).exists()) {
                                                                DataSnapshot s = statsSnap.child(bookId);

                                                                long activeReaders = 0L;
                                                                long totalReadingMinutes = 0L;

                                                                Object arObj = s.child("activeReadersCount").getValue();
                                                                if (arObj instanceof Long) {
                                                                    activeReaders = (Long) arObj;
                                                                } else if (arObj instanceof Integer) {
                                                                    activeReaders = ((Integer) arObj).longValue();
                                                                }

                                                                Object trObj = s.child("totalReadingTime").getValue();
                                                                if (trObj instanceof Long) {
                                                                    totalReadingMinutes = (Long) trObj;
                                                                } else if (trObj instanceof Integer) {
                                                                    totalReadingMinutes = ((Integer) trObj).longValue();
                                                                }

                                                                double aNorm = Math.tanh(activeReaders / 1000.0);
                                                                double tNorm = Math.tanh(totalReadingMinutes / 10000.0);
                                                                activityScore = 0.7 * aNorm + 0.3 * tNorm;
                                                            }

                                                            // ---- rating score ----
                                                            double ratingScore = 0.0;
                                                            if (reviewsSnap.child(bookId).exists()) {
                                                                DataSnapshot rSnap = reviewsSnap.child(bookId);

                                                                double sum = 0.0;
                                                                int c = 0;
                                                                for (DataSnapshot rv : rSnap.getChildren()) {
                                                                    Object val = rv.child("rating").getValue();
                                                                    double v = 0.0;
                                                                    if (val instanceof Long) {
                                                                        v = ((Long) val).doubleValue();
                                                                    } else if (val instanceof Double) {
                                                                        v = (Double) val;
                                                                    } else if (val instanceof Integer) {
                                                                        v = ((Integer) val).doubleValue();
                                                                    }
                                                                    if (v > 0) {
                                                                        sum += v;
                                                                        c++;
                                                                    }
                                                                }

                                                                if (c > 0) {
                                                                    // normalize average rating (0..5) -> (0..1)
                                                                    ratingScore = Math.max(
                                                                            0.0,
                                                                            Math.min(1.0, (sum / c) / 5.0)
                                                                    );
                                                                }
                                                            }

                                                            // ---- final hybrid score ----
                                                            double finalScore =
                                                                    W_PREF     * prefScore +
                                                                            W_SIMILAR  * collabScore +
                                                                            W_ACTIVITY * activityScore +
                                                                            W_RATING   * ratingScore;

                                                            scored.add(new ScoredBook(book, bookId, finalScore));
                                                        }

                                                        // sort desc by score
                                                        Collections.sort(scored, new Comparator<ScoredBook>() {
                                                            @Override
                                                            public int compare(ScoredBook o1, ScoredBook o2) {
                                                                return Double.compare(o2.score, o1.score);
                                                            }
                                                        });

                                                        // take topN, return only Book objects
                                                        List<Book> result = new ArrayList<>();
                                                        int taken = 0;
                                                        for (ScoredBook s : scored) {
                                                            result.add(s.book);
                                                            taken++;
                                                            if (taken >= topN) break;
                                                        }

                                                        Log.d(TAG, "getRecommendations() returning " + result.size() + " books");
                                                        // Each result[i].getBookId() is now NON-null ✅
                                                        cb.onSuccess(result);
                                                    }

                                                    @Override
                                                    public void onCancelled(@NonNull DatabaseError error) {
                                                        cb.onFailure(error.toException());
                                                    }
                                                });
                                            }

                                            @Override
                                            public void onCancelled(@NonNull DatabaseError error) {
                                                cb.onFailure(error.toException());
                                            }
                                        });
                                    }

                                    @Override
                                    public void onCancelled(@NonNull DatabaseError error) {
                                        cb.onFailure(error.toException());
                                    }
                                });
                            }

                            @Override
                            public void onCancelled(@NonNull DatabaseError error) {
                                cb.onFailure(error.toException());
                            }
                        });
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        cb.onFailure(error.toException());
                    }
                });
    }

    /**
     * preferenceMatchScore:
     * - Perfect category match = +1.0
     * - Fuzzy tag matches add +0.5 each, capped at +1.0 from tags
     *
     * NOTE: prefTags is currently always empty in your code (you never filled it),
     * but I keep the logic in case you later add it.
     */
    private double preferenceMatchScore(Book book, List<String> prefCats, List<String> prefTags) {
        double score = 0.0;

        // category exact match
        if (book.getCategory() != null &&
                prefCats != null &&
                prefCats.contains(book.getCategory())) {
            score += 1.0;
        }

        // fuzzy tag match
        if (book.getTags() != null && prefTags != null) {
            for (String tag : book.getTags()) {
                if (tag == null) continue;
                for (String pt : prefTags) {
                    if (pt == null) continue;
                    if (tag.toLowerCase().contains(pt.toLowerCase())
                            || pt.toLowerCase().contains(tag.toLowerCase())) {
                        score += 0.5;
                        break;
                    }
                }
            }
        }

        return Math.min(1.0, score);
    }

    /** Internal helper for sorting scored results */
    private static class ScoredBook {
        Book book;
        String id;
        double score;
        ScoredBook(Book b, String id, double s) {
            book = b;
            this.id = id;
            score = s;
        }
    }
}
