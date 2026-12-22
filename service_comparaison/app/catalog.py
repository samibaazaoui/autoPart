"""FAISS HNSW catalogue + reference images on disk. Row number == FAISS id == image file name."""
import json
import os
import threading

import faiss
import numpy as np
from PIL import Image

from .config import Settings


class Catalog:
    def __init__(self, directory: str, dim: int, s: Settings):
        self.s = s
        self.image_dir = os.path.join(directory, "images")
        os.makedirs(self.image_dir, exist_ok=True)
        self.index_path = os.path.join(directory, "index.faiss")
        self.ids_path = os.path.join(directory, "ids.json")
        self.lock = threading.Lock()
        self._pending = 0

        if os.path.exists(self.index_path) and os.path.exists(self.ids_path):
            self.index = faiss.read_index(self.index_path)
            with open(self.ids_path, encoding="utf-8") as f:
                self.ids: list[str] = json.load(f)
            if self.index.d != dim:
                raise RuntimeError(
                    f"Catalog dimension {self.index.d} != model dimension {dim}. "
                    f"Delete '{directory}' and re-import the catalog.")
            if self.index.ntotal != len(self.ids):
                raise RuntimeError("index.faiss and ids.json are out of sync.")
        else:
            self.index = faiss.IndexHNSWFlat(dim, s.faiss_m, faiss.METRIC_INNER_PRODUCT)
            self.index.hnsw.efConstruction = s.ef_construction
            self.ids = []
        self.index.hnsw.efSearch = s.ef_search

    def _image_path(self, row: int) -> str:
        return os.path.join(self.image_dir, f"{row}.jpg")

    def add_batch(self, part_ids: list[str], vecs: np.ndarray, images: list[Image.Image]) -> int:
        """Reference images are stored first, so the index never points to a missing file."""
        with self.lock:
            start = self.index.ntotal
            for off, img in enumerate(images):
                ref = img.copy()
                ref.thumbnail((self.s.stored_image_max_side,) * 2)
                ref.save(self._image_path(start + off), "JPEG", quality=92)
            self.index.add(np.ascontiguousarray(vecs, dtype="float32"))
            self.ids.extend(part_ids)
            self._pending += len(part_ids)
            return self.index.ntotal

    def save(self) -> None:
        """Atomic: write to temp files, then replace."""
        with self.lock:
            faiss.write_index(self.index, self.index_path + ".tmp")
            with open(self.ids_path + ".tmp", "w", encoding="utf-8") as f:
                json.dump(self.ids, f)
            os.replace(self.index_path + ".tmp", self.index_path)
            os.replace(self.ids_path + ".tmp", self.ids_path)
            self._pending = 0

    def maybe_save(self, every: int) -> None:
        if self._pending >= every:
            self.save()

    def search(self, vec: np.ndarray, k: int) -> list[dict]:
        with self.lock:
            if self.index.ntotal == 0:
                return []
            scores, rows = self.index.search(vec.reshape(1, -1).astype("float32"),
                                             min(k, self.index.ntotal))
        return [{"row": int(r), "part_id": self.ids[r], "score": round(float(sc), 4)}
                for sc, r in zip(scores[0], rows[0]) if r >= 0]

    def load_image(self, row: int) -> Image.Image | None:
        path = self._image_path(row)
        return Image.open(path).convert("RGB") if os.path.exists(path) else None