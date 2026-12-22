"""Two-stage search: FAISS top-K (global embedding) -> deep re-ranking of the best N."""
import time

import torch

from .catalog import Catalog
from .config import Settings
from .encoder import Encoder
from .scoring import _r, score_pair


class Retrieval:
    def __init__(self, encoder: Encoder, catalog: Catalog, s: Settings):
        self.encoder, self.catalog, self.s = encoder, catalog, s

    @torch.inference_mode()
    def search(self, img, limit: int = 5, top_k: int | None = None, rerank_n: int | None = None) -> dict:
        s = self.s
        top_k, rerank_n = top_k or s.retrieval_top_k, rerank_n or s.rerank_top_n

        t0 = time.perf_counter()
        cls_q, p_q, m_q = self.encoder.forward([img])          # query encoded once
        t1 = time.perf_counter()
        hits = self.catalog.search(cls_q[0].numpy(), top_k)
        t2 = time.perf_counter()

        cands = []
        for h in hits[:rerank_n]:
            ref = self.catalog.load_image(h["row"])
            if ref is not None:
                cands.append((h, ref))

        results = []
        if cands:
            cls_c, p_c, m_c = self.encoder.forward([r for _, r in cands])
            for i, (h, _) in enumerate(cands):
                r = score_pair(cls_q[0], p_q[0], m_q[0], cls_c[i], p_c[i], m_c[i], s)
                results.append({"part_id": h["part_id"], "score": round(r["score"], 4),
                                "faiss_score": h["score"], "components": _r(r["components"])})
        results.sort(key=lambda r: -r["score"])

        seen, unique = set(), []                                 # best photo per part_id
        for r in results:
            if r["part_id"] not in seen:
                seen.add(r["part_id"])
                unique.append(r)
        t3 = time.perf_counter()

        return {
            "results": unique[:limit],
            "candidates_reranked": len(cands),
            "timings_ms": {"encode_query": round((t1 - t0) * 1000, 1),
                           "faiss": round((t2 - t1) * 1000, 1),
                           "rerank": round((t3 - t2) * 1000, 1)},
        }