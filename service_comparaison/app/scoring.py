"""Pair scoring (global + masked patch Chamfer + aligned patches) and optional left/right mirror check."""
import torch
from PIL import Image, ImageOps

from .config import Settings
from .encoder import Encoder
from .preprocessing import PATCH, layout


def _r(d: dict) -> dict:
    return {k: round(v, 4) for k, v in d.items()}


def _local_chamfer(p_a, m_a, p_b, m_b, radius: int) -> float:
    """Chamfer restricted to a spatial window: a patch may only match patches within `radius`
    grid cells. A valid patch with no partner in its window counts as similarity 0."""
    n = p_a.shape[0]
    g = int(n ** 0.5)
    pos = torch.arange(n)
    r, c = pos // g, pos % g
    near = ((r[:, None] - r[None, :]).abs() <= radius) & ((c[:, None] - c[None, :]).abs() <= radius)
    ok = near & m_a[:, None] & m_b[None, :]
    sim = (p_a @ p_b.T).masked_fill(~ok, float("-inf"))
    ab, ba = sim.max(dim=1).values, sim.max(dim=0).values
    ab = torch.where(torch.isfinite(ab), ab, torch.zeros_like(ab))[m_a]
    ba = torch.where(torch.isfinite(ba), ba, torch.zeros_like(ba))[m_b]
    return float((0.5 * (ab.mean() + ba.mean())).clamp(min=0))


def score_pair(cls_a, p_a, m_a, cls_b, p_b, m_b, s: Settings) -> dict:
    global_sim = float((cls_a * cls_b).sum().clamp(min=0))

    sim = p_a[m_a] @ p_b[m_b].T                       # padding patches are excluded
    best_ab = sim.max(dim=1).values
    best_ba = sim.max(dim=0).values
    chamfer = float((0.5 * (best_ab.mean() + best_ba.mean())).clamp(min=0))

    both = m_a & m_b
    aligned = float((p_a[both] * p_b[both]).sum(-1).mean().clamp(min=0)) if both.any() else 0.0

    local = _local_chamfer(p_a, m_a, p_b, m_b, s.local_radius)
    score = (s.w_global * global_sim + s.w_chamfer * chamfer
             + s.w_aligned * aligned + s.w_local * local)
    return {
        "score": score,
        "components": {"dino_global": global_sim, "patch_chamfer": chamfer,
                       "patch_aligned": aligned, "patch_local": local},
        "best_ab": best_ab,
        "idx_a": m_a.nonzero(as_tuple=True)[0],
    }


def _orientation(direct: float, mirrored: float, s: Settings) -> str:
    delta = mirrored - direct
    if delta > s.orient_margin and mirrored >= s.t_low:
        return "opposite_side"
    if delta < -s.orient_margin:
        return "same_side"
    return "ambiguous"


def _verdict(score: float, orientation: str, s: Settings) -> tuple[str, bool]:
    """Visual verdict only: image similarity never proves automotive compatibility."""
    if orientation == "opposite_side":
        return "OPPOSITE_SIDE", False
    if score >= s.t_high:
        if orientation == "same_side":
            return "VISUALLY_SIMILAR", True
        return "VISUALLY_SIMILAR_ORIENTATION_UNVERIFIED", True
    if score >= s.t_low:
        return "REVIEW_REQUIRED", False
    return "VISUALLY_DIFFERENT", False


def _mismatch_regions(best_ab, idx_a, img_size, model_size, grid, k) -> list[dict]:
    """Weakest-matching patches of image 1, as boxes normalised to the ORIGINAL image (overlay-ready)."""
    ox, oy, nw, nh = layout(*img_size, model_size)
    vals, order = torch.topk(best_ab, k=min(k, best_ab.numel()), largest=False)
    out = []
    for v, o in zip(vals.tolist(), order.tolist()):
        r, c = divmod(int(idx_a[o]), grid)
        x1, x2 = ((c * PATCH - ox) / nw, ((c + 1) * PATCH - ox) / nw)
        y1, y2 = ((r * PATCH - oy) / nh, ((r + 1) * PATCH - oy) / nh)
        clamp = lambda z: round(min(1.0, max(0.0, z)), 4)
        out.append({"box": [clamp(x1), clamp(y1), clamp(x2), clamp(y2)],
                    "best_match_similarity": round(v, 4)})
    return out


@torch.inference_mode()
def compare(enc: Encoder, a: Image.Image, b: Image.Image, s: Settings,
            check_orientation: bool = True) -> dict:
    views = [a, b] + ([ImageOps.mirror(b)] if check_orientation else [])
    cls, patches, masks = enc.forward(views)
    direct = score_pair(cls[0], patches[0], masks[0], cls[1], patches[1], masks[1], s)

    orientation = {"status": "not_checked", "verified": False}
    status = "not_checked"
    if check_orientation:
        mirrored = score_pair(cls[0], patches[0], masks[0], cls[2], patches[2], masks[2], s)
        status = _orientation(direct["score"], mirrored["score"], s)
        orientation = {
            "status": status,
            "verified": status != "ambiguous",
            "direct_score": round(direct["score"], 4),
            "mirrored_score": round(mirrored["score"], 4),
            "delta": round(mirrored["score"] - direct["score"], 4),
        }

    verdict, similar = _verdict(direct["score"], status, s)
    return {
        "verdict": verdict,
        "visually_similar": similar,
        "score": round(direct["score"], 4),
        "components": _r(direct["components"]),
        "orientation": orientation,
        "mismatch_regions": _mismatch_regions(
            direct["best_ab"], direct["idx_a"], a.size, s.dino_size, enc.grid, s.mismatch_regions),
    }