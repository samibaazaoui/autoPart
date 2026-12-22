"""Calibration helper: measure each score component on labelled pairs, search fusion weights,
suggest thresholds, and report precision / recall / false-acceptance per condition.

Usage (from the project root):  python -m scripts.evaluate_pairs pairs.csv

CSV header:  image1,image2,label[,condition][,part_id]      (paths relative to the CSV file)
  label      same | different | opposite   (case-insensitive)
               same      same part, any angle / lighting / colour / framing
               different look-alike but different part
               opposite  mirrored counterpart (left vs right)
  condition  optional free text, e.g. same_color, different_color, different_angle,
             different_lighting, different_framing, similar_part, left_right
  part_id    optional group id of the part in image1. When present (>= 10 groups), pairs are split
             70/15/15 BY GROUP: weights are chosen on train, thresholds on validation, and every
             reported metric comes from the held-out test groups. Without it, everything is
             computed on the same pairs and is optimistic.
"""
import csv
import itertools
import os
import sys

import numpy as np
from PIL import Image, ImageOps

COMPONENTS = ["dino_global", "patch_chamfer", "patch_aligned", "patch_local"]
LABELS = {"same", "different", "opposite"}
REQUIRED = {"image1", "image2", "label"}
STATUSES = ["same_side", "ambiguous", "opposite_side"]
MIN_GROUPS = 10


# ----------------------------------------------------------------------------- metrics
def auc(pos: np.ndarray, neg: np.ndarray) -> float:
    """P(score_pos > score_neg), ties count 1/2. Rank-based: O(n log n), no pairwise matrix."""
    pos, neg = np.asarray(pos, dtype=float), np.asarray(neg, dtype=float)
    n_p, n_n = len(pos), len(neg)
    if n_p == 0 or n_n == 0:
        return float("nan")
    _, inv, counts = np.unique(np.concatenate([pos, neg]), return_inverse=True, return_counts=True)
    ranks = (np.cumsum(counts) - (counts - 1) / 2.0)[inv]
    return float((ranks[:n_p].sum() - n_p * (n_p + 1) / 2.0) / (n_p * n_n))


def weight_grid(step: float = 0.05, k: int = 4):
    n = round(1 / step)
    for c in itertools.product(range(n + 1), repeat=k - 1):
        if sum(c) <= n:
            yield np.array([*c, n - sum(c)]) * step


def thresholds(scores: np.ndarray, y: np.ndarray, prec: float = 0.95, rec: float = 0.95):
    """t_high: lowest threshold keeping precision >= prec. t_low: highest threshold keeping recall >= rec."""
    order = np.argsort(-scores)
    s, yy = scores[order], y[order]
    tp, fp = np.cumsum(yy), np.cumsum(1 - yy)
    precision, recall = tp / (tp + fp), tp / max(yy.sum(), 1)
    hi = np.where(precision >= prec)[0]
    lo = np.where(recall >= rec)[0]
    return (float(s[hi[-1]]) if len(hi) else None), (float(s[lo[0]]) if len(lo) else None)


def metrics(scores: np.ndarray, labels: np.ndarray, t: float) -> dict:
    """Accept a pair when score >= t. Positive class = 'same'."""
    same, acc = labels == "same", scores >= t
    tp, fp, fn = int((acc & same).sum()), int((acc & ~same).sum()), int((~acc & same).sum())
    prec = tp / (tp + fp) if tp + fp else float("nan")
    rec = tp / (tp + fn) if tp + fn else float("nan")
    f1 = 2 * prec * rec / (prec + rec) if prec == prec and rec == rec and prec + rec > 0 else float("nan")
    return {"precision": prec, "recall": rec, "f1": f1,
            "far": fp / max(int((~same).sum()), 1),     # false acceptance rate
            "frr": fn / max(int(same.sum()), 1)}        # false rejection rate


# ----------------------------------------------------------------------------- reporting
def _has_both(labels: np.ndarray) -> bool:
    return bool((labels == "same").any() and (labels != "same").any())


def split_by_group(groups: np.ndarray, seed: int = 0):
    """70/15/15 split by group id, so no part appears in more than one subset."""
    uniq = np.array(sorted(set(groups)))
    np.random.default_rng(seed).shuffle(uniq)
    n_tr, n_va = max(1, round(0.70 * len(uniq))), max(1, round(0.15 * len(uniq)))
    sets = (set(uniq[:n_tr]), set(uniq[n_tr:n_tr + n_va]), set(uniq[n_tr + n_va:]))
    return tuple(np.array([g in s for g in groups]) for s in sets)


def auc_table(X: np.ndarray, labels: np.ndarray, s) -> None:
    same, diff, opp = labels == "same", labels == "different", labels == "opposite"
    print("\nAUC (1.0 = perfect separation, 0.5 = chance)")
    print(f"{'component':16s} {'same/different':>15s} {'same/opposite':>15s} {'same/rest':>11s}")
    cur = np.array([s.w_global, s.w_chamfer, s.w_aligned, s.w_local])
    for name, x in [*zip(COMPONENTS, X.T), ("current fusion", X @ cur)]:
        print(f"{name:16s} {auc(x[same], x[diff]):15.3f} {auc(x[same], x[opp]):15.3f} "
              f"{auc(x[same], x[~same]):11.3f}")


def confusion(labels: np.ndarray, status: np.ndarray) -> None:
    print("\nOrientation check (rows = label, columns = detected status)")
    print(f"{'':12s}" + "".join(f"{c:>15s}" for c in STATUSES))
    for lab in ("same", "different", "opposite"):
        m = labels == lab
        if m.any():
            print(f"{lab:12s}" + "".join(f"{int((status[m] == c).sum()):15d}" for c in STATUSES))
    print("  'opposite_side' is a visual hypothesis, never proof of incompatibility.")


def per_condition(scores: np.ndarray, labels: np.ndarray, conds: np.ndarray, t: float) -> None:
    print(f"\nPer condition at t_high={t:.3f}  (same: accepted = recall; other labels: accepted = false acceptance)")
    for cond in sorted(set(conds)):
        for lab in ("same", "different", "opposite"):
            m = (conds == cond) & (labels == lab)
            if m.any():
                kind = "recall" if lab == "same" else "false-accept"
                print(f"  {cond or '(none)':22s} {lab:10s} n={int(m.sum()):3d}  "
                      f"mean score {scores[m].mean():.3f}  {kind} {(scores[m] >= t).mean():.0%}")


def report(X, labels, status, s, conditions=None, groups=None) -> None:
    X, labels, status = np.asarray(X), np.asarray(labels), np.asarray(status)
    conds = np.asarray(conditions) if conditions is not None else np.array([""] * len(labels))
    n = len(labels)
    print(f"\npairs: same={(labels == 'same').sum()} different={(labels == 'different').sum()} "
          f"opposite={(labels == 'opposite').sum()}")

    if groups is not None and len(set(groups)) >= MIN_GROUPS:
        tr, va, te = split_by_group(np.asarray(groups))
        print(f"split by part_id: train={tr.sum()} validation={va.sum()} test={te.sum()} pairs "
              f"-> metrics below are on the TEST groups")
    else:
        tr = va = te = np.ones(n, dtype=bool)
        print("WARNING: no part_id column (or fewer than 10 groups): weights, thresholds and metrics use "
              "the same pairs, so results are optimistic.")

    if te.sum() == 0:
        print("Test set is empty; add more part groups.")
        return
    auc_table(X[te], labels[te], s)
    confusion(labels[te], status[te])

    if not (_has_both(labels[tr]) and _has_both(labels[va]) and _has_both(labels[te])):
        print("\nTrain, validation and test each need 'same' and non-'same' pairs for the weight search.")
        return

    ranked = sorted(((auc((X[tr] @ w)[labels[tr] == "same"], (X[tr] @ w)[labels[tr] != "same"]), tuple(w))
                     for w in weight_grid()), reverse=True)
    print("\nTop fusion weights (global, chamfer, aligned, local) by train AUC, same vs rest")
    for a, w in ranked[:5]:
        print(f"  AUC {a:.3f}  w = {tuple(round(float(v), 2) for v in w)}")
    best = np.array(ranked[0][1])

    t_high, t_low = thresholds(X[va] @ best, (labels[va] == "same").astype(int))
    if t_high is None:
        print("\nNo threshold reaches 95% precision on the validation pairs.")
        return
    note = ""
    if t_low is not None and t_low > t_high:
        t_low, note = t_high, "  (classes separate cleanly: no review band needed)"
    t_low_txt = f"{t_low:.4f}" if t_low is not None else "n/a"
    print(f"\nThresholds chosen on validation for the best weights: t_high={t_high:.4f} "
          f"(precision>=95%), t_low={t_low_txt}{note}")

    m = metrics(X[te] @ best, labels[te], t_high)
    print(f"\nTest metrics at t_high  precision={m['precision']:.3f} recall={m['recall']:.3f} "
          f"F1={m['f1']:.3f}  false-accept={m['far']:.1%}  false-reject={m['frr']:.1%}")
    per_condition(X[te] @ best, labels[te], conds[te], t_high)


# ----------------------------------------------------------------------------- input
def read_rows(csv_path: str):
    """Validates columns, labels and image paths BEFORE any model is loaded."""
    with open(csv_path, encoding="utf-8-sig", newline="") as f:
        reader = csv.DictReader(f)
        rows, cols = list(reader), set(reader.fieldnames or [])
    if REQUIRED - cols:
        sys.exit(f"missing CSV columns: {sorted(REQUIRED - cols)}")
    labels = [r["label"].strip().lower() for r in rows]
    if set(labels) - LABELS:
        sys.exit(f"unknown labels: {sorted(set(labels) - LABELS)}; expected {sorted(LABELS)}")
    base = os.path.dirname(os.path.abspath(csv_path))
    missing = [r[k].strip() for r in rows for k in ("image1", "image2")
               if not os.path.isfile(os.path.join(base, r[k].strip()))]
    if missing:
        sys.exit(f"{len(missing)} image path(s) not found, first ones: {missing[:10]}")
    return base, rows, labels


def _load(path: str) -> Image.Image:
    return ImageOps.exif_transpose(Image.open(path)).convert("RGB")


def main(csv_path: str) -> None:
    base, rows, labels = read_rows(csv_path)

    from tqdm import tqdm

    from app.config import settings
    from app.encoder import Encoder
    from app.scoring import compare

    enc = Encoder(settings)
    X, status = [], []
    for r in tqdm(rows, desc="pairs"):
        res = compare(enc, _load(os.path.join(base, r["image1"].strip())),
                      _load(os.path.join(base, r["image2"].strip())), settings, True)
        X.append([res["components"][k] for k in COMPONENTS])
        status.append(res["orientation"]["status"])

    conds = [(r.get("condition") or "").strip() for r in rows]
    groups = [(r.get("part_id") or "").strip() for r in rows] if "part_id" in rows[0] else None
    if groups is not None and not all(groups):
        groups = None
    report(np.array(X), labels, status, settings, conds, groups)


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit("usage: python -m scripts.evaluate_pairs pairs.csv")
    main(sys.argv[1])