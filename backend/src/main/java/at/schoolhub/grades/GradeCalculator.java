package at.schoolhub.grades;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Notenberechnung (österreichische Notenskala 1–5), bewusst einfach und nachvollziehbar:
 * <ol>
 *   <li>Punkte werden über den Notenschlüssel in eine Note umgerechnet (z. B. ab 89 % eine 1).</li>
 *   <li>Je Bereich: gewichteter Schnitt der Leistungen (Gewicht je Spalte, Standard 1).</li>
 *   <li>Gesamt: gewichteter Schnitt der Bereiche nach ihrem Gewicht – Bereiche ohne Noten zählen nicht.</li>
 *   <li>Vorschlag: gerundet, x,5 zugunsten der Schülerin bzw. des Schülers.</li>
 * </ol>
 */
public final class GradeCalculator {

    private GradeCalculator() {
    }

    public record Key(double one, double two, double three, double four) {
        public static Key parse(String s) {
            try {
                String[] p = s.split(",");
                Key k = new Key(Double.parseDouble(p[0].strip()), Double.parseDouble(p[1].strip()),
                        Double.parseDouble(p[2].strip()), Double.parseDouble(p[3].strip()));
                if (!(k.one > k.two && k.two > k.three && k.three > k.four && k.four > 0 && k.one <= 100)) throw new IllegalArgumentException();
                return k;
            } catch (RuntimeException e) {
                throw new IllegalArgumentException("Notenschlüssel muss vier fallende Prozentwerte haben, z. B. 89,76,63,50");
            }
        }

        public String format() {
            return fmt(one) + "," + fmt(two) + "," + fmt(three) + "," + fmt(four);
        }

        private static String fmt(double d) {
            return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d);
        }

        public int gradeFor(double percent) {
            if (percent >= one) return 1;
            if (percent >= two) return 2;
            if (percent >= three) return 3;
            if (percent >= four) return 4;
            return 5;
        }
    }

    /** Eine bewertete Leistung: Note (1–5) und Gewicht innerhalb ihres Bereichs. */
    public record Value(long categoryId, double grade, double weight) {
    }

    public record Category(long id, double weight) {
    }

    public record Result(Map<Long, Double> categoryAverages, Double average, Integer suggestion) {
    }

    public static Result compute(List<Category> categories, List<Value> values) {
        Map<Long, Double> sums = new java.util.HashMap<>();
        Map<Long, Double> weights = new java.util.HashMap<>();
        for (Value v : values) {
            sums.merge(v.categoryId(), v.grade() * v.weight(), Double::sum);
            weights.merge(v.categoryId(), v.weight(), Double::sum);
        }
        Map<Long, Double> averages = new java.util.LinkedHashMap<>();
        double total = 0, totalWeight = 0;
        for (Category c : categories) {
            Double w = weights.get(c.id());
            if (w == null || w == 0) continue;
            double avg = sums.get(c.id()) / w;
            averages.put(c.id(), round2(avg));
            if (c.weight() > 0) {
                total += avg * c.weight();
                totalWeight += c.weight();
            }
        }
        Double average = totalWeight == 0 ? null : round2(total / totalWeight);
        return new Result(averages, average, average == null ? null : suggestion(average));
    }

    /** Rundung zugunsten der Schüler:innen: 2,50 → 2; 2,51 → 3. */
    public static int suggestion(double average) {
        return (int) Math.max(1, Math.min(5, Math.ceil(average - 0.5)));
    }

    /**
     * Notenrechner: Welche Note braucht man bei einer weiteren Leistung (Bereich {@code categoryId},
     * Gewicht {@code weight}), damit der Vorschlag {@code target} oder besser lautet?
     *
     * @return die schlechteste noch reichende Note (1–5), {@code null} wenn selbst eine 1 nicht reicht.
     */
    public static Integer required(List<Category> categories, List<Value> values, long categoryId, double weight, int target) {
        for (int g = 5; g >= 1; g--) {
            List<Value> with = new ArrayList<>(values);
            with.add(new Value(categoryId, g, weight));
            Result r = compute(categories, with);
            if (r.suggestion() != null && r.suggestion() <= target) return g;
        }
        return null;
    }

    static double round2(double d) {
        return Math.round(d * 100) / 100.0;
    }
}
