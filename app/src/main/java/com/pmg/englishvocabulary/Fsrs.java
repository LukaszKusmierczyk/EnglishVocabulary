package com.pmg.englishvocabulary;

import static java.lang.Math.*;

// FSRS-6, default parameters. https://github.com/open-spaced-repetition/fsrs4anki/wiki/The-Algorithm
final class Fsrs {
    static final long DAY = 86400000L, MINUTE = 60000L;
    static final String[] RATINGS = {"Again", "Hard", "Good", "Easy"};
    private static final double[] INITIAL = {0.212, 1.2931, 2.3065, 8.2956};
    private static final double DECAY = -0.1542;
    private static final double FACTOR = pow(0.9, 1 / DECAY) - 1;
    final double stability, difficulty;

    Fsrs(double s, double d) {
        stability = max(0.001, s);
        difficulty = min(10, max(1, d));
    }

    private static double initialDifficulty(int grade) {
        return 6.4133 - exp(0.8334 * (grade - 1)) + 1;
    }

    static Fsrs review(double s, double d, long elapsed, int grade) {
        if (grade < 1 || grade > 4) throw new IllegalArgumentException();
        if (s <= 0) return new Fsrs(INITIAL[grade - 1], initialDifficulty(grade));
        long days = max(0, elapsed / DAY);
        double nextD = 0.001 * initialDifficulty(4)
                + 0.999 * (d - (10 - d) * 3.0194 * (grade - 3) / 9);
        double recall = pow(1 + FACTOR * days / s, DECAY);
        double nextS;
        if (days == 0) {
            double change = exp(0.5425 * (grade - 3 + 0.0912)) * pow(s, -0.0658);
            nextS = s * (grade == 1 ? change : max(1, change));
        } else if (grade == 1) {
            nextS = min(s / exp(0.5425 * 0.0912),
                    1.4835 * pow(d, -0.0614) * (pow(s + 1, 0.2629) - 1) * exp(1.6483 * (1 - recall)));
        } else {
            double weight = grade == 2 ? 0.6014 : grade == 4 ? 1.8729 : 1;
            nextS = s * (1 + exp(1.8722) * (11 - d) * pow(s, -0.1666)
                    * (exp(0.796 * (1 - recall)) - 1) * weight);
        }
        return new Fsrs(nextS, nextD);
    }

    long interval(int retention) {
        double days = stability * (pow(retention / 100.0, 1 / DECAY) - 1) / FACTOR;
        return min(36500, max(1, round(days))) * DAY;
    }
}
