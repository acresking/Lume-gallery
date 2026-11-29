package il.luma.gallery;

import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Finds existing folders that can be joined without contradicting photo membership. */
final class FaceReconciliation {
  record Pair(String source, String destination) {}

  static List<Pair> find(
      FaceSamples bank,
      Map<String, LinkedHashSet<String>> members,
      Map<String, String> names,
      AtomicBoolean cancel) {
    List<String> ids = new ArrayList<>(members.keySet());
    int[] nearest = new int[ids.size()];
    Arrays.fill(nearest, -1);
    double[] best = new double[ids.size()];
    double[] runner = new double[ids.size()];
    for (int i = 0; i < ids.size() && !cancel.get(); i++) {
      String left = ids.get(i);
      if (members.get(left).isEmpty()) continue;
      for (int j = i + 1; j < ids.size(); j++) {
        String right = ids.get(j);
        if (members.get(right).isEmpty()
            || (!automatic(names.get(left)) && !automatic(names.get(right)))
            || !Collections.disjoint(members.get(left), members.get(right))) continue;
        double score = agreement(bank.samples.get(left), bank.samples.get(right));
        rank(i, j, score, nearest, best, runner);
        rank(j, i, score, nearest, best, runner);
      }
    }
    List<Pair> pairs = new ArrayList<>();
    if (cancel.get()) return pairs;
    for (int i = 0; i < ids.size(); i++) {
      int j = nearest[i];
      if (j <= i
          || nearest[j] != i
          || (best[i] < .90 && (best[i] - runner[i] < .035 || best[j] - runner[j] < .035)))
        continue;
      String left = ids.get(i);
      String right = ids.get(j);
      boolean keepRight =
          !automatic(names.get(right))
              || (automatic(names.get(left))
                  && members.get(right).size() > members.get(left).size());
      pairs.add(keepRight ? new Pair(left, right) : new Pair(right, left));
    }
    return pairs;
  }

  private static boolean automatic(String name) {
    return name != null && name.matches("אדם [0-9]+");
  }

  private static void rank(
      int index, int candidate, double score, int[] nearest, double[] best, double[] runner) {
    if (score > best[index]) {
      runner[index] = best[index];
      best[index] = score;
      nearest[index] = candidate;
    } else {
      runner[index] = Math.max(runner[index], score);
    }
  }

  private static double agreement(List<float[]> left, List<float[]> right) {
    if (left == null || right == null || left.isEmpty() || right.isEmpty()) return 0;
    double best = 0;
    int bestLeft = -1, bestRight = -1;
    for (int i = 0; i < left.size(); i++) {
      for (int j = 0; j < right.size(); j++) {
        if (left.get(i).length != right.get(j).length) continue;
        double score = AiIndex.cosine(left.get(i), right.get(j));
        if (score > best) {
          best = score;
          bestLeft = i;
          bestRight = j;
        }
      }
    }
    if (best >= .66) return best;
    if (best < .58) return 0;
    // At moderate confidence require a second, independent pair of examples.
    for (int i = 0; i < left.size(); i++) {
      if (i == bestLeft) continue;
      for (int j = 0; j < right.size(); j++) {
        if (j != bestRight
            && left.get(i).length == right.get(j).length
            && AiIndex.cosine(left.get(i), right.get(j)) >= .55) return best;
      }
    }
    return 0;
  }
}
